import json
import logging
import uuid
from decimal import Decimal
import os
import random
import string
import pyotp
import qrcode
import io
import base64
from datetime import timedelta

from django.contrib import messages
from django.contrib.auth import authenticate, login, logout, update_session_auth_hash
from django.contrib.auth.decorators import login_required
from django.views.decorators.csrf import ensure_csrf_cookie, csrf_exempt
from django.views.decorators.http import require_POST
from django.core.paginator import Paginator
from django.db import transaction
from django.db.models import Q, Count, Sum
from django.http import HttpResponse, JsonResponse
from django.shortcuts import get_object_or_404, redirect, render
from django.urls import reverse
from django.utils.http import url_has_allowed_host_and_scheme
from django.utils import timezone
from django.conf import settings
from django.core.signing import TimestampSigner, SignatureExpired, BadSignature

from apps.accounts.models import User, OTPToken, KYCRequest, KYCSettings, ActivityLog
from apps.accounts.services import send_brevo_email
from apps.catalog.models import Category, Product, ProductVariant, ProductSuggestion, ProductKey, ProductImage
from apps.common.models import Currency, SocialMediaLink, SiteAnnouncement
from apps.notifications.models import Notification, NotificationSetting
from apps.notifications.services import notify_bulk, notify_user
from apps.orders.models import Order, OrderLog, Coupon, OrderItem
from apps.payments.models import DepositRequest, PaymentGatewayIntegration, PaymentMethod, WithdrawalRequest
from apps.site.forms import (
    LoginForm, RegisterForm, PaymentGatewayIntegrationForm, PaymentMethodForm, CurrencyForm, ModerateUserForm, 
    ProductForm, CategoryForm, KYCRequestForm, KYCSettingsForm, ChangePasswordForm, 
    CouponForm, SendNotificationForm, AdminChatForm, SiteAnnouncementForm, 
    ChatCannedReplyForm, SupportSettingsForm, ProductSuggestionForm, NotificationSettingForm,
    TestimonialForm, PlatformStatisticForm
)
from apps.support.models import ChatRoom, ChatMessage, ChatCannedReply, SupportSettings
from apps.wallets.models import Wallet
from apps.wallets.services import (
    get_or_create_wallet, track_pending_deposit, freeze_funds, credit_wallet,
    debit_wallet, finalize_withdrawal, release_funds
)
from apps.common.decorators import super_admin_required, staff_required, admin_required, support_required, finance_required, kyc_required

logger = logging.getLogger(__name__)
signer = TimestampSigner()

# ==========================================
# --- AUTHENTICATION HELPERS (V3) ---
# ==========================================

def v3_generate_otp(user, purpose):
    OTPToken.objects.filter(user=user, purpose=purpose, is_used=False).update(is_used=True)
    code = ''.join(random.choices(string.digits, k=6))
    expires_at = timezone.now() + timedelta(minutes=10)
    token = OTPToken.objects.create(user=user, code=code, purpose=purpose, expires_at=expires_at)
    logger.info("V3 OTP generated for user=%s purpose=%s", user.pk, purpose)
    return token

def v3_send_otp_email(user, otp_token):
    logger.info("Sending V3 OTP email for user=%s purpose=%s", user.pk, otp_token.purpose)
    from apps.common.tenant_utils import get_current_store
    active_store = getattr(user, 'store', None) or get_current_store()
    store_name = active_store.name if active_store else "رقميات"
    store_brand = active_store.name if active_store else "رقميات | RAQAMIYAT"
    
    from apps.common.email_templates import build_raqamiyat_email_html
    is_reg = otp_token.purpose == OTPToken.Purpose.REGISTRATION
    is_login = otp_token.purpose == OTPToken.Purpose.LOGIN
    subject = (
        f"{otp_token.code} — رمز تفعيل حسابك | {store_name}"
        if is_reg
        else (f"{otp_token.code} — رمز تسجيل الدخول | {store_name}" if is_login else f"{otp_token.code} — رمز التحقق | {store_name}")
    )
    heading = "تفعيل حسابك الجديد" if is_reg else ("تأكيد تسجيل الدخول" if is_login else "تأكيد العملية")
    badge_text = "تفعيل الحساب" if is_reg else ("دخول آمن" if is_login else "تأكيد الهوية")
    intro_html = (
        "أهلاً بك في متجر رقميات! استخدم رمز التفعيل التالي لإكمال تسجيلك والبدء بالتسوق:"
        if is_reg
        else "نحن نحمي حسابك! أدخل رمز التحقق التالي داخل التطبيق لتأكيد تسجيل دخولك:"
    )
    from django.conf import settings as _dj_settings
    base_site_url = getattr(_dj_settings, "SITE_URL", "https://raqamiyatapp.com").rstrip("/")
    if active_store and getattr(active_store, "primary_domain", None):
        base_site_url = f"https://{active_store.primary_domain}"
    quick_fill_url = f"{base_site_url}/app/otp-fill/?code={otp_token.code}"
    json_ld = (
        f'<script type="application/ld+json">{{"@context":"http://schema.org","@type":"EmailMessage",'
        f'"description":"رمز التحقق الخاص بك في {store_name} هو {otp_token.code}",'
        f'"potentialAction":{{"@type":"ViewAction","target":"{quick_fill_url}","name":"نسخ وتعبئة الرمز"}}}}</script>'
    )
    html_content = build_raqamiyat_email_html(
        brand_title=store_brand,
        store_name=store_name,
        badge_text=badge_text,
        heading=heading,
        greeting_name=user.get_full_name() or getattr(user, "display_name", "") or "",
        intro_html=intro_html,
        otp_code=otp_token.code,
        otp_label="رمز التحقق المكون من 6 أرقام",
        cta_text="نسخ وتعبئة الرمز في التطبيق ⚡",
        cta_url=quick_fill_url,
        preheader=f"{otp_token.code} هو رمز التحقق الخاص بك في {store_name} — صالح لمدة 10 دقائق",
        json_ld_script=json_ld,
    )
    purpose_text = "لتفعيل حسابك" if is_reg else ("لتسجيل الدخول" if is_login else "لإتمام العملية")
    text_content = (
        f"رمز التحقق الخاص بك {purpose_text} في {store_name}:\n\n"
        f"Verification code: {otp_token.code}\n\n"
        f"أو افتح الرابط لتعبئة الرمز في التطبيق:\n{quick_fill_url}\n\n"
        f"صالح لمدة 10 دقائق فقط."
    )
    import threading
    threading.Thread(
        target=send_brevo_email,
        kwargs={
            "to_email": user.email,
            "to_name": user.get_full_name() or user.email,
            "subject": subject,
            "html_content": html_content,
            "text_content": text_content,
            "store": active_store
        }
    ).start()
    return True

def v3_verify_otp_logic(user, code, purpose):
    raw_code = str(code or "").strip()
    if raw_code:
        raw_code = raw_code.translate(str.maketrans("٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹", "01234567890123456789"))
    clean_purpose = str(purpose or "").strip().lower()
    otp = OTPToken.objects.filter(user=user, code=raw_code, purpose=clean_purpose, is_used=False, expires_at__gt=timezone.now()).first()
    if otp:
        otp.is_used = True; otp.save(update_fields=["is_used", "updated_at"]); return True
    return False

def v3_security_redirect(methods):
    if not methods: return redirect("dashboard")
    m = methods[0]
    if m == "APP": return redirect("site_2fa_verify")
    if m == "SP": return redirect("site_sp_verify")
    return redirect("site_verify_otp")

def v3_get_required_methods(user, action_type):
    if getattr(user, "otp_exempt", False):
        return []
    method_map = {
        "login": user.security_login_method,
        "deposit": user.security_deposit_method,
        "purchase": user.security_purchase_method,
        "withdraw": user.security_withdraw_method,
        "settings": "SP" if user.security_password_enabled else "NONE"
    }
    pref = method_map.get(action_type, "NONE")
    
    # Force Email OTP if never verified (one-time requirement for new accounts)
    if action_type == "login" and not user.email_verified:
        return ["EMAIL"]
        
    if pref == "NONE": return []
    if pref == "EMAIL": return ["EMAIL"]
    if pref == "APP":
        return ["APP"] if user.totp_enabled else ["EMAIL"]
    if pref == "BOTH":
        return ["APP", "EMAIL"] if user.totp_enabled else ["EMAIL"]
    if pref == "SP":
        return ["SP"] if user.security_password else ["EMAIL"]
    return []

def v3_init_verification(request, user, action_type):
    # Clear any old pending action to prevent cross-contamination
    if "v3_pending_action_id" in request.session:
        del request.session["v3_pending_action_id"]
        
    # Check if user has any security methods enabled
    methods = v3_get_required_methods(user, action_type)
    if not methods: 
        return True # No security methods configured, bypass
    
    # Check for 5-minute cooldown bound to specific action_type
    last_verified = request.session.get(f"v3_action_verified_at_{action_type}")
    if last_verified:
        try:
            if (timezone.now() - timezone.datetime.fromisoformat(last_verified)).total_seconds() < 300:
                return True # Within 5-minute cooldown for this specific action, bypass
        except:
            pass
            
    # Proceed with verification
    request.session["v3_auth_uid"] = str(user.id)
    request.session["v3_auth_methods"] = methods
    request.session["v3_auth_purpose"] = action_type
    request.session["v3_auth_next"] = request.get_full_path()
    
    first_method = methods[0]
    if first_method == "EMAIL":
        otp_sent = v3_send_otp_email(user, v3_generate_otp(user, action_type))
        request.session["v3_otp_sent_success"] = otp_sent
    else:
        request.session["v3_otp_sent_success"] = True
        
    return False # Always return False to trigger redirect to verification

def v3_redirect_to_verification(request, methods):
    if not methods: 
        next_url = request.session.get("v3_auth_next", "dashboard")
        return redirect(next_url)
    first = methods[0]
    if first == "EMAIL": return redirect("site_verify_otp")
    if first == "APP": return redirect("site_2fa_verify")
    if first == "SP": return redirect("site_sp_verify")
    next_url = request.session.get("v3_auth_next", "dashboard")
    return redirect(next_url)

def clean_verification_session(request):
    """Cleans up authentication session keys after successful verification."""
    keys = ["v3_auth_uid", "v3_auth_methods", "v3_auth_purpose", "v3_new_email", "v3_pending_action_id", "v3_auth_next", "v3_pending_purchase", "v3_otp_sent_success"]
    for k in keys:
        if k in request.session:
            del request.session[k]

def complete_pending_financial_action(request, user):
    """
    Checks for any pending financial action (deposit or withdrawal) in the session
    and marks it as verified. Triggers notifications and messages.
    """
    pending_action_id = request.session.get("v3_pending_action_id")
    if pending_action_id:
        from apps.payments.models import DepositRequest, WithdrawalRequest
        
        # Check Deposit
        deposit = DepositRequest.objects.filter(id=pending_action_id, user=user).first()
        if deposit:
            deposit.is_verified = True
            deposit.save(update_fields=["is_verified"])
            
            # Notify user
            send_financial_notification(
                user=user,
                title="تم استلام طلب الإيداع",
                body=f"تم استلام طلب الإيداع الخاص بك رقم {deposit.id} بقيمة {deposit.amount} {deposit.currency.code}. سيتم مراجعته من قبل الإدارة قريباً."
            )
            # Notify staff
            from apps.notifications.services import notify_staff
            notify_staff(
                title="طلب إيداع جديد",
                body=f"قام {user.email} بتقديم طلب إيداع بقيمة {deposit.amount} {deposit.currency.code}",
                action_url=f"/control/deposits/{deposit.id}/",
                category='admin_new_deposit'
            )
            
            messages.success(request, "تم التحقق وتقديم طلب الإيداع بنجاح.")
            del request.session["v3_pending_action_id"]
            
            # Determine next URL
            next_url = request.session.get("v3_auth_next", "dashboard_deposits")
            clean_verification_session(request)
            return redirect(next_url)
            
        # Check Withdrawal
        withdrawal = WithdrawalRequest.objects.filter(id=pending_action_id, user=user).first()
        if withdrawal:
            withdrawal.is_verified = True
            withdrawal.save(update_fields=["is_verified"])
            
            # Notify user
            send_financial_notification(
                user=user,
                title="تم استلام طلب السحب",
                body=f"تم استلام طلب السحب الخاص بك رقم {withdrawal.id} بقيمة {withdrawal.amount} {withdrawal.currency.code}. سيتم مراجعته من قبل الإدارة قريباً."
            )
            # Notify staff
            from apps.notifications.services import notify_staff
            notify_staff(
                title="طلب سحب جديد",
                body=f"قام {user.email} بتقديم طلب سحب بقيمة {withdrawal.amount} {withdrawal.currency.code}",
                action_url=f"/control/withdrawals/{withdrawal.id}/",
                category='admin_new_withdrawal'
            )
            
            messages.success(request, "تم التحقق وتقديم طلب السحب بنجاح.")
            del request.session["v3_pending_action_id"]
            
            # Determine next URL
            next_url = request.session.get("v3_auth_next", "dashboard_withdrawals")
            clean_verification_session(request)
            return redirect(next_url)
            
    return None

def complete_pending_purchase(request, user):
    """
    Checks for any pending purchase in the session and completes it using create_order service.
    """
    pending_purchase = request.session.get("v3_pending_purchase")
    if pending_purchase:
        variant_id = pending_purchase.get("variant_id")
        coupon_code = pending_purchase.get("coupon_code")
        metadata = pending_purchase.get("metadata", {})
        
        from apps.orders.services import create_order
        from apps.catalog.models import ProductVariant
        
        variant = get_object_or_404(ProductVariant, id=variant_id)
        coupon = None
        if coupon_code:
            coupon = Coupon.objects.filter(code__iexact=coupon_code).first()
            
        try:
            order = create_order(
                customer=user,
                variant_id=variant_id,
                quantity=pending_purchase.get("quantity", 1),
                coupon=coupon,
                metadata=metadata,
                shipping_name=pending_purchase.get("shipping_name"),
                shipping_phone=pending_purchase.get("shipping_phone"),
                shipping_address=pending_purchase.get("shipping_address"),
            )
            
            # Success
            messages.success(request, "تم إتمام الشراء بنجاح.")
            
            # Clear pending purchase session keys
            del request.session["v3_pending_purchase"]
            clean_verification_session(request)
            
            # Redirect to order detail so they see the keys/live status immediately!
            return redirect(f"{reverse('dashboard_order_detail', kwargs={'pk': order.id})}?new=1")
                
        except Exception as e:
            messages.error(request, f"فشل إتمام الشراء: {str(e)}")
            # Clear pending purchase session keys to prevent loop
            if "v3_pending_purchase" in request.session:
                del request.session["v3_pending_purchase"]
            clean_verification_session(request)
            # Redirect back to the product details page
            return redirect(reverse("product_detail", kwargs={"pk": variant.product.id}))
            
    return None

def v3_verify_sp_view(request):
    uid, purpose = request.session.get("v3_auth_uid"), request.session.get("v3_auth_purpose")
    if not uid: return redirect("site_login")
    from apps.common.tenant_utils import bypass_tenant_filter
    with bypass_tenant_filter():
        user = get_object_or_404(User.all_objects, id=uid)
    methods = request.session.get("v3_auth_methods", ["SP"])
    
    if request.method == "POST":
        password = request.POST.get("password")
        from django.contrib.auth.hashers import check_password
        if user.security_password and check_password(password, user.security_password):
            remaining = [m for m in methods if m != "SP"]
            request.session["v3_auth_methods"] = remaining
            
            if remaining:
                if remaining[0] == "EMAIL":
                    otp_sent = v3_send_otp_email(user, v3_generate_otp(user, purpose))
                    request.session["v3_otp_sent_success"] = otp_sent
                return v3_redirect_to_verification(request, remaining)
            
            # All verified
            user.backend = 'apps.stores.auth_backend.TenantModelBackend'
            login(request, user)
            
            # Set grace period for BOTH keys
            now_iso = timezone.now().isoformat()
            request.session["v3_action_verified_at"] = now_iso
            if purpose:
                request.session[f"v3_action_verified_at_{purpose}"] = now_iso
            request.session["v3_sp_verified_at"] = now_iso
            
            # Complete pending purchase or financial action
            purchase_redirect = complete_pending_purchase(request, user)
            if purchase_redirect:
                return purchase_redirect
                
            financial_redirect = complete_pending_financial_action(request, user)
            if financial_redirect:
                return financial_redirect

            next_url = request.session.get("v3_auth_next")
            clean_verification_session(request)
                
            invalid_redirects = ["/auth/login/", "/auth/verify-otp/", "/auth/register/", reverse("site_login"), reverse("site_verify_otp"), reverse("site_register")]
            if next_url and next_url not in invalid_redirects and _is_safe_redirect(next_url, request):
                return redirect(next_url)
            return redirect("control_dashboard" if (user.is_staff and getattr(request, 'store', None) is None) else "dashboard")
            
        messages.error(request, "كلمة مرور الحماية غير صحيحة.")
        
    return render(request, "site/v3/v3_sp_verify.html", {"purpose": purpose})

# ==========================================
# --- AUTH VIEWS (V3) ---
# ==========================================
# --- AUTHENTICATION (V3) ---
# ==========================================

def _get_client_ip_for_sso(request):
    if not request:
        return ""
    xff = (request.META.get("HTTP_X_FORWARDED_FOR") or "").strip()
    if xff:
        return xff.split(",")[0].strip()
    return (request.META.get("REMOTE_ADDR") or "").strip()


def _bind_user_to_app_ticket(request, user, ticket):
    """
    Upgrades the Android WebView session stored inside a signed SSO ticket
    so that completing Google OAuth inside Chrome Custom Tabs authenticates
    the in-app WebView session in the database and cache simultaneously.
    """
    if not user or not getattr(user, "is_authenticated", False):
        return False
    try:
        import datetime
        import time as _time
        from django.core import signing
        from django.core.cache import cache
        from django.contrib.auth import SESSION_KEY, BACKEND_SESSION_KEY, HASH_SESSION_KEY
        from django.contrib.sessions.models import Session

        data = {}
        if ticket:
            try:
                data = signing.loads(str(ticket).strip(), salt="raqamiyat_app_ticket", max_age=1800) or {}
            except Exception as sig_exc:
                logger.warning("Ticket signature decode warning: %s", sig_exc)

        skey = (data.get("skey") or "").strip()
        tid = (data.get("tid") or "").strip()
        uid_str = user._meta.pk.value_to_string(user)

        # Store in cache AND PostgreSQL UserSession so /api/app/session/ works across all workers and IPv4/IPv6 dual-stack
        try:
            if tid:
                cache.set(f"app_sso_tid_{tid}", uid_str, 900)
                from apps.accounts.models import UserSession
                UserSession.objects.update_or_create(
                    refresh_jti=f"app_sso:{tid[:180]}",
                    defaults={
                        "user": user,
                        "is_active": True,
                        "last_seen_at": timezone.now(),
                        "user_agent": (request.META.get("HTTP_USER_AGENT") or "")[:300],
                    },
                )
            if skey:
                cache.set(f"app_sso_skey_{skey}", uid_str, 900)
            if ticket:
                cache.set(f"app_sso_tkt_{str(ticket).strip()[:64]}", uid_str, 900)
            client_ip = _get_client_ip_for_sso(request)
            if client_ip:
                cache.set(f"app_sso_ip_{client_ip}", {"uid": uid_str, "ts": _time.time()}, 180)
        except Exception as cache_exc:
            logger.warning("App SSO cache/DB store warning: %s", cache_exc)

        if not skey:
            return True

        SessionCls = request.session.__class__
        wv_session = SessionCls(session_key=skey)
        existing_data = {}
        try:
            sess_obj = Session.objects.filter(session_key=skey).first()
            if sess_obj:
                existing_data = wv_session.decode(sess_obj.session_data) or {}
        except Exception:
            existing_data = {}

        backend = "apps.stores.auth_backend.TenantModelBackend"
        existing_data[SESSION_KEY] = uid_str
        existing_data[BACKEND_SESSION_KEY] = backend
        existing_data[HASH_SESSION_KEY] = user.get_session_auth_hash()

        active_store = getattr(request, "store", None)
        if not active_store and data.get("store_id"):
            from apps.stores.models import Store
            from apps.common.tenant_utils import bypass_tenant_filter
            with bypass_tenant_filter():
                active_store = Store.objects.filter(pk=data.get("store_id")).first()

        existing_data["session_scope"] = str(active_store.pk) if active_store else "main"
        existing_data["last_activity"] = timezone.now().timestamp()
        existing_data.pop("app_sso_pending", None)

        encoded_data = wv_session.encode(existing_data)
        cookie_age = getattr(settings, "SESSION_COOKIE_AGE", 7 * 24 * 3600)
        expire_date = timezone.now() + datetime.timedelta(seconds=cookie_age)
        Session.objects.update_or_create(
            session_key=skey,
            defaults={
                "session_data": encoded_data,
                "expire_date": expire_date,
            },
        )
        try:
            if user.last_session_key != skey:
                user.last_session_key = skey
                user.save(update_fields=["last_session_key"])
        except Exception:
            pass
        return True
    except Exception as exc:
        logger.warning("Failed to bind user to app ticket: %s", exc)
        return False


def _build_app_google_login_context(request, active_store=None, force_from_app=False):
    import uuid
    from django.core import signing
    from urllib.parse import urlencode
    from allauth.socialaccount.models import SocialApp

    ua = (request.META.get("HTTP_USER_AGENT") or "")
    client_app_tid = (request.GET.get("app_tid") or "").strip()[:64]
    is_app_webview = bool(force_from_app) or bool(client_app_tid) or ("RaqamiyatAndroid" in ua) or (request.GET.get("from_app") == "1")

    tid = client_app_tid or request.session.get("app_sso_tid")
    if not tid:
        tid = uuid.uuid4().hex
    request.session["app_sso_tid"] = tid
    if is_app_webview:
        request.session["app_sso_pending"] = True
        request.session.modified = True
        try:
            request.session.save()
        except Exception:
            pass

    ticket_payload = {
        "skey": request.session.session_key or "",
        "tid": tid,
        "store_id": str(active_store.pk) if active_store else "",
        "from_app": bool(is_app_webview),
    }
    app_sso_ticket = signing.dumps(ticket_payload, salt="raqamiyat_app_ticket")

    client_ip = _get_client_ip_for_sso(request)
    if client_ip and is_app_webview:
        try:
            from django.core.cache import cache
            cache.set(f"app_sso_pending_ip_{client_ip}", app_sso_ticket, 900)
        except Exception:
            pass

    client_id = getattr(settings, "GOOGLE_CLIENT_ID", "") or ""
    if not client_id:
        try:
            app = SocialApp.objects.filter(provider="google").first()
            if app and app.client_id:
                client_id = app.client_id
        except Exception:
            pass
    if not client_id:
        client_id = "723304203570-h9erhh2qklh8l77hkfr7pb3covp50par.apps.googleusercontent.com"

    platform_url = (getattr(settings, "SITE_URL", "https://raqamiyatapp.com") or "https://raqamiyatapp.com").rstrip("/")
    redirect_uri = f"{platform_url}/accounts/google/login/callback/"
    params = {
        "client_id": client_id,
        "redirect_uri": redirect_uri,
        "response_type": "code",
        "scope": "openid email profile",
        "access_type": "online",
        "prompt": "select_account",
        "state": f"app_{app_sso_ticket}",
    }
    google_url = f"https://accounts.google.com/o/oauth2/v2/auth?{urlencode(params)}"

    return {
        "app_sso_ticket": app_sso_ticket,
        "app_google_login_url": google_url,
    }


@ensure_csrf_cookie
def v3_login_view(request):
    active_store = getattr(request, 'store', None)

    if request.user.is_authenticated:
        # Multi-Tenant isolation: check if user belongs to this context
        user_belongs = True
        if active_store is None:
            if getattr(request.user, "store_id", None) is not None:
                from apps.common.tenant_utils import bypass_tenant_filter
                with bypass_tenant_filter():
                    is_owner = request.user.owned_stores.exists()
                if not is_owner and not (request.user.is_superuser or request.user.is_staff or getattr(request.user, "role", None) in ["super_admin", "admin"]):
                    user_belongs = False
        else:
            if not (request.user.is_superuser or request.user.is_staff or getattr(request.user, "role", None) in ["super_admin", "admin"]):
                from apps.stores.models import StoreEmployee
                from apps.common.tenant_utils import bypass_tenant_filter
                with bypass_tenant_filter():
                    user_belongs = (
                        request.user.store_id == active_store.pk or
                        request.user.pk == active_store.owner_id or
                        StoreEmployee.objects.filter(store=active_store, user=request.user).exists()
                    )

        if user_belongs:
            return redirect("control_dashboard" if (request.user.is_staff and getattr(request, 'store', None) is None) else "dashboard")
        else:
            # Alien session: do not flush session, simply treat as anonymous so user can log in
            from django.contrib.auth.models import AnonymousUser
            request.user = AnonymousUser()

    form = LoginForm(request.POST or None)
    if request.method == "POST" and form.is_valid():
        user = authenticate(request, username=form.cleaned_data["email"], password=form.cleaned_data["password"])
        if user:
            if not user.is_active:
                messages.error(request, "الحساب معطل.")
                ctx = {"form": form}
                ctx.update(_build_app_google_login_context(request, active_store))
                return render(request, "site/v3/v3_login.html", ctx)

            # Multi-Tenant isolation:
            # - On main platform (active_store=None): reject users linked to any store (except store owners/staff)
            # - On store tenant (active_store set): only allow users linked to THIS store (or owner/employees/staff)
            if active_store is None:
                if user.store_id is not None:
                    from apps.common.tenant_utils import bypass_tenant_filter
                    with bypass_tenant_filter():
                        is_owner = user.owned_stores.exists()
                    if not is_owner and not (user.is_superuser or user.is_staff or getattr(user, "role", None) in ["super_admin", "admin"]):
                        messages.error(request, "هذا الحساب مرتبط بمتجر فرعي ولا يمكنه تسجيل الدخول هنا. يرجى التوجه إلى صفحة تسجيل الدخول الخاصة بمتجرك.")
                        ctx = {"form": form}
                        ctx.update(_build_app_google_login_context(request, active_store))
                        return render(request, "site/v3/v3_login.html", ctx)
            else:
                if not (user.is_superuser or user.is_staff or getattr(user, "role", None) in ["super_admin", "admin"]):
                    from apps.stores.models import StoreEmployee
                    from apps.common.tenant_utils import bypass_tenant_filter
                    with bypass_tenant_filter():
                        user_pk_str = str(user.pk)
                        owner_id_str = str(active_store.owner_id) if getattr(active_store, 'owner_id', None) else None
                        user_store_str = str(user.store_id) if user.store_id else None
                        store_pk_str = str(active_store.pk) if getattr(active_store, 'pk', None) else None
                        is_store_member = (
                            user.store_id is None or  # Main platform users can access sub-stores
                            (user_store_str and user_store_str == store_pk_str) or
                            (owner_id_str and owner_id_str == user_pk_str) or
                            StoreEmployee.objects.filter(store=active_store, user=user).exists()
                        )
                    if not is_store_member:
                        messages.error(request, "هذا الحساب مرتبط بمتجر فرعي آخر.")
                        ctx = {"form": form}
                        ctx.update(_build_app_google_login_context(request, active_store))
                        return render(request, "site/v3/v3_login.html", ctx)

            # Ensure backend is set for session authentication
            user.backend = 'apps.stores.auth_backend.TenantModelBackend'

            # Tag session scope
            session_scope = str(active_store.pk) if active_store else "main"
            request.session["session_scope"] = session_scope

            # Check security settings only if user exists
            if v3_init_verification(request, user, "login"):
                login(request, user)
                request.session["session_scope"] = session_scope
                get_or_create_wallet(user)
                return redirect("control_dashboard" if (user.is_staff and getattr(request, 'store', None) is None) else "dashboard")

            methods = request.session.get("v3_auth_methods", [])
            if not methods:
                login(request, user)
                request.session["session_scope"] = session_scope
                get_or_create_wallet(user)
                return redirect("dashboard")

            # If next param is present and safe, store it; otherwise default to dashboard
            next_param = request.GET.get("next") or request.POST.get("next")
            if next_param and _is_safe_redirect(next_param):
                request.session["v3_auth_next"] = next_param
            elif request.session.get("v3_auth_purpose") == "login":
                request.session["v3_auth_next"] = reverse("dashboard")

            return v3_redirect_to_verification(request, methods)

        if getattr(request, '_sub_store_account_detected', False):
            messages.error(request, "هذا الحساب مرتبط بمتجر فرعي ولا يمكنه تسجيل الدخول في المنصة الرئيسية. يرجى تسجيل الدخول من رابط المتجر الخاص بك.")
        else:
            messages.error(request, "بيانات الدخول غير صحيحة.")
    ctx = {"form": form}
    ctx.update(_build_app_google_login_context(request, active_store))
    return render(request, "site/v3/v3_login.html", ctx)

@ensure_csrf_cookie
def v3_register_view(request):
    if request.user.is_authenticated:
        return redirect("dashboard")
    form = RegisterForm(request.POST or None)
    if request.method == "POST":
        if form.is_valid():
            try:
                with transaction.atomic():
                    user = User.objects.create_user(
                        email=form.cleaned_data["email"],
                        password=form.cleaned_data["password"],
                        phone=form.cleaned_data["phone"],
                        first_name=form.cleaned_data["first_name"],
                        last_name=form.cleaned_data["last_name"],
                        store=getattr(request, 'store', None)
                    )
                    wallet = get_or_create_wallet(user)
                    pref_curr_id = request.POST.get("preferred_currency")
                    if pref_curr_id:
                        try:
                            from apps.common.models import Currency
                            curr_obj = Currency.all_objects.filter(id=pref_curr_id, is_active=True).first()
                            if curr_obj and wallet.currency_id != curr_obj.id:
                                wallet.currency = curr_obj
                                wallet.save(update_fields=["currency"])
                        except Exception:
                            pass
                    otp = v3_generate_otp(user, OTPToken.Purpose.REGISTRATION)
                    if v3_send_otp_email(user, otp):
                        request.session["v3_auth_uid"], request.session["v3_auth_purpose"] = str(user.id), OTPToken.Purpose.REGISTRATION
                        return redirect("site_verify_otp")
                    else:
                        raise Exception("فشل إرسال رمز التحقق إلى البريد الإلكتروني، يرجى المحاولة لاحقاً.")
            except Exception as e:
                form.add_error(None, str(e))
                messages.error(request, str(e))
        else:
            seen_msgs = set()
            for field, errors in form.errors.items():
                for error in errors:
                    if error not in seen_msgs:
                        seen_msgs.add(error)
                        messages.error(request, error)
    return render(request, "site/v3/v3_register.html", {"form": form, "form_data": request.POST})

def _is_safe_redirect(url, request=None):
    if not url:
        return False
    try:
        from urllib.parse import urlparse
        parsed = urlparse(url)
        allowed = {request.get_host()} if request is not None else set()
        if not url_has_allowed_host_and_scheme(
            url,
            allowed_hosts=allowed,
            require_https=(request.is_secure() if request is not None else not settings.DEBUG),
        ):
            return False
        if request is None and (parsed.netloc or parsed.scheme or url.startswith("//")):
            return False
        path = parsed.path.rstrip("/")
        blocked = [
            "/auth/login",
            "/auth/verify-otp",
            "/auth/register",
            "/auth/logout",
            "/auth/forgot-password",
            "/auth/reset-password",
            "/auth/2fa-verify",
            "/auth/sp-verify",
        ]
        for b in blocked:
            if path == b.rstrip("/"):
                return False
        return True
    except Exception:
        return False

def v3_verify_otp_view(request):
    uid, purpose = request.session.get("v3_auth_uid"), request.session.get("v3_auth_purpose")
    if not uid:
        if request.user.is_authenticated:
            return redirect("control_dashboard" if (request.user.is_staff and getattr(request, 'store', None) is None) else "dashboard")
        return redirect("site_login")
    from apps.common.tenant_utils import bypass_tenant_filter
    with bypass_tenant_filter():
        user = get_object_or_404(User.all_objects, id=uid)
    methods = request.session.get("v3_auth_methods", ["EMAIL"])
    
    # Check if the initial OTP send failed
    otp_sent_success = request.session.get("v3_otp_sent_success", True)
    
    settings_obj = KYCSettings.get_settings()
    last_otp = OTPToken.objects.filter(user=user, purpose=purpose).order_by("-created_at").first()
    if last_otp and (timezone.now() - last_otp.created_at).total_seconds() > 180:
        user.otp_resend_count = 0
        user.save(update_fields=["otp_resend_count"])
    base_cd = getattr(settings_obj, 'otp_base_cooldown', 30) or 30
    current_cooldown_limit = min(base_cd * (2 ** min(user.otp_resend_count, 2)), 60)
    remaining_cooldown = 0
    if last_otp and otp_sent_success:
        seconds_passed = (timezone.now() - last_otp.created_at).total_seconds()
        if seconds_passed < current_cooldown_limit: remaining_cooldown = int(current_cooldown_limit - seconds_passed)
    is_locked = False
    if user.otp_lockout_until and user.otp_lockout_until > timezone.now(): is_locked = True
    
    if not otp_sent_success:
        messages.error(request, "فشل إرسال رمز التحقق إلى بريدك الإلكتروني. يرجى المحاولة مرة أخرى.")
        # Clear the flag so the message doesn't keep appearing, and let them retry
        request.session["v3_otp_sent_success"] = True
        
    if request.method == "POST":
        if is_locked: return render(request, "site/v3/v3_otp_verify.html", {"user_email": user.email, "remaining_cooldown": remaining_cooldown, "is_locked": True})
        action = request.POST.get("action")
        if action == "resend":
            if remaining_cooldown > 0:
                messages.error(request, f"يرجى الانتظار {remaining_cooldown} ثانية.")
                return render(request, "site/v3/v3_otp_verify.html", {"user_email": user.email, "remaining_cooldown": remaining_cooldown})
            otp = v3_generate_otp(user, purpose)
            if v3_send_otp_email(user, otp):
                user.otp_resend_count += 1; user.save()
                messages.success(request, "تم إعادة إرسال الرمز.")
                return redirect("site_verify_otp")
        code = request.POST.get("code")
        if v3_verify_otp_logic(user, code, purpose):
            user.otp_failed_attempts = 0
            user.otp_lockout_until = None
            user.otp_resend_count = 0
            user.save()
            if purpose in [OTPToken.Purpose.REGISTRATION, "login"]:
                user.email_verified = True
                user.save()
                try:
                    from allauth.account.models import EmailAddress
                    EmailAddress.objects.update_or_create(
                        user=user,
                        email=user.email,
                        defaults={'verified': True, 'primary': True}
                    )
                except Exception:
                    pass
            if purpose == "email_change":
                new_email = request.session.get("v3_new_email")
                if new_email:
                    user.email = new_email; user.username = new_email; user.save()
                    messages.success(request, "تم تغيير البريد الإلكتروني بنجاح.")
            
            remaining = [m for m in methods if m != "EMAIL"]
            request.session["v3_auth_methods"] = remaining
            
            if remaining:
                return v3_redirect_to_verification(request, remaining)
            
            user.backend = 'apps.stores.auth_backend.TenantModelBackend'
            login(request, user)

            session_scope = str(request.store.pk) if getattr(request, 'store', None) else "main"
            request.session["session_scope"] = session_scope
            get_or_create_wallet(user)

            # Explicitly sync user.last_session_key to avoid race condition with AccountStatusMiddleware
            if request.session.session_key:
                from django.contrib.sessions.models import Session
                if user.last_session_key and user.last_session_key != request.session.session_key:
                    Session.objects.filter(session_key=user.last_session_key).delete()
                user.last_session_key = request.session.session_key
                user.save(update_fields=["last_session_key"])
            request.session["last_activity"] = timezone.now().timestamp()
            
            now_iso = timezone.now().isoformat()
            request.session["v3_action_verified_at"] = now_iso
            if purpose:
                request.session[f"v3_action_verified_at_{purpose}"] = now_iso
            request.session["v3_sp_verified_at"] = now_iso

            # Complete pending purchase or financial action
            purchase_redirect = complete_pending_purchase(request, user)
            if purchase_redirect:
                return purchase_redirect
                
            financial_redirect = complete_pending_financial_action(request, user)
            if financial_redirect:
                return financial_redirect

            next_url = request.session.get("v3_auth_next")
            clean_verification_session(request)
            
            if next_url and _is_safe_redirect(next_url):
                return redirect(next_url)
            return redirect("control_dashboard" if (user.is_staff and getattr(request, 'store', None) is None) else "dashboard")
        user.otp_failed_attempts += 1
        if user.otp_failed_attempts >= settings_obj.otp_max_attempts:
            user.otp_lockout_until = timezone.now() + timedelta(minutes=15)
            user.otp_failed_attempts = 0 
            user.save()
        messages.error(request, "رمز التحقق غير صحيح.")
    return render(request, "site/v3/v3_otp_verify.html", {"user_email": user.email, "remaining_cooldown": remaining_cooldown, "is_locked": is_locked})

def v3_2fa_verify_view(request):
    uid, purpose = request.session.get("v3_auth_uid"), request.session.get("v3_auth_purpose")
    if not uid:
        if request.user.is_authenticated:
            return redirect("control_dashboard" if (request.user.is_staff and getattr(request, 'store', None) is None) else "dashboard")
        return redirect("site_login")
    from apps.common.tenant_utils import bypass_tenant_filter
    with bypass_tenant_filter():
        user = get_object_or_404(User.all_objects, id=uid)
    methods = request.session.get("v3_auth_methods", ["APP"])
    if request.method == "POST":
        code = request.POST.get("code")
        if user.totp_secret and pyotp.TOTP(user.totp_secret).verify(code):
            remaining = [m for m in methods if m != "APP"]
            request.session["v3_auth_methods"] = remaining
            if remaining and remaining[0] == "EMAIL":
                otp_sent = v3_send_otp_email(user, v3_generate_otp(user, purpose))
                request.session["v3_otp_sent_success"] = otp_sent
                return redirect("site_verify_otp")
            
            user.backend = 'apps.stores.auth_backend.TenantModelBackend'
            login(request, user)

            session_scope = str(request.store.pk) if getattr(request, 'store', None) else "main"
            request.session["session_scope"] = session_scope
            get_or_create_wallet(user)

            # Explicitly sync user.last_session_key and terminate previous session
            if request.session.session_key:
                from django.contrib.sessions.models import Session
                if user.last_session_key and user.last_session_key != request.session.session_key:
                    Session.objects.filter(session_key=user.last_session_key).delete()
                user.last_session_key = request.session.session_key
                user.save(update_fields=["last_session_key"])
            request.session["last_activity"] = timezone.now().timestamp()
                
            now_iso = timezone.now().isoformat()
            request.session["v3_action_verified_at"] = now_iso
            if purpose:
                request.session[f"v3_action_verified_at_{purpose}"] = now_iso
            
            # Complete pending purchase or financial action
            purchase_redirect = complete_pending_purchase(request, user)
            if purchase_redirect:
                return purchase_redirect
                
            financial_redirect = complete_pending_financial_action(request, user)
            if financial_redirect:
                return financial_redirect

            next_url = request.session.get("v3_auth_next")
            clean_verification_session(request)
            
            if next_url and _is_safe_redirect(next_url):
                return redirect(next_url)
            return redirect("control_dashboard" if (user.is_staff and getattr(request, 'store', None) is None) else "dashboard")
        messages.error(request, "الرمز غير صحيح.")
    return render(request, "site/v3/v3_2fa_verify.html")

@login_required
def v3_2fa_setup_view(request):
    if not v3_init_verification(request, request.user, "settings"):
        return v3_security_redirect(request.session.get("v3_auth_methods", []))
        
    user = request.user
    if user.totp_enabled:
        if request.method == "POST" and request.POST.get("action") == "disable":
            user.totp_enabled = False; user.totp_secret = None; user.save()
            messages.success(request, "تم تعطيل المصادقة الثنائية."); return redirect("site_2fa_setup")
        return render(request, "site/v3/v3_2fa_setup.html", {"enabled": True})
    if not user.totp_secret: user.totp_secret = pyotp.random_base32(); user.save()
    totp = pyotp.TOTP(user.totp_secret); provisioning_url = totp.provisioning_uri(name=user.email, issuer_name="Raqamiyat")
    qr = qrcode.QRCode(version=1, box_size=10, border=5); qr.add_data(provisioning_url); qr.make(fit=True)
    img = qr.make_image(fill_color="black", back_color="white"); buffered = io.BytesIO(); img.save(buffered, format="PNG")
    qr_base64 = base64.b64encode(buffered.getvalue()).decode()
    if request.method == "POST":
        if totp.verify(request.POST.get("code")):
            user.totp_enabled = True; user.save(); messages.success(request, "تم تفعيل المصادقة الثنائية بنجاح."); return redirect("dashboard")
        messages.error(request, "الرمز غير صحيح.")
    return render(request, "site/v3/v3_2fa_setup.html", {"qr_base64": qr_base64, "secret": user.totp_secret, "enabled": False})

def v3_forgot_password_view(request):
    if request.method == "POST":
        email = request.POST.get("email", "").lower().strip()
        active_store = getattr(request, "store", None)
        store_filter = {"store": active_store} if active_store else {"store__isnull": True}
        from apps.common.tenant_utils import bypass_tenant_filter
        with bypass_tenant_filter():
            user = (
                User.all_objects.filter(email__iexact=email, is_active=True, **store_filter).first()
                or User.all_objects.filter(email__iexact=email, is_active=True, store__isnull=True).first()
            )
        if user:
            from django.contrib.auth.tokens import default_token_generator
            token = default_token_generator.make_token(user)
            
            # Determine store branding dynamically
            store_name = active_store.name if active_store else "رقميات"
            store_brand = active_store.name if active_store else "رقميات | RAQAMIYAT"
            
            # Build base URL depending on context
            if active_store:
                base_url = f"{request.scheme}://{request.get_host()}"
            else:
                base_url = settings.SITE_URL
                
            from apps.common.email_templates import build_raqamiyat_email_html
            reset_url = urljoin(base_url, reverse('site_reset_password')) + f"?token={token}&uid={user.id}"
            subject = f"رابط استعادة كلمة المرور | {store_name}"
            html_content = build_raqamiyat_email_html(
                brand_title=store_brand,
                store_name=store_name,
                badge_text="استعادة كلمة المرور",
                heading="تعيين كلمة مرور جديدة",
                greeting_name=user.get_full_name() or getattr(user, "display_name", "") or "",
                intro_html="لقد تلقينا طلباً لإعادة تعيين كلمة المرور لحسابك. اضغط على الزر أدناه لاختيار كلمة مرور جديدة:",
                cta_text="إعادة تعيين كلمة المرور",
                cta_url=reset_url,
                secondary_note="هذا الرابط صالح لفترة محدودة فقط لحماية حسابك.",
                preheader=f"رابط إعادة تعيين كلمة المرور الخاص بك في {store_name}",
            )
            if send_brevo_email(user.email, user.get_full_name() or user.display_name or user.email, subject, html_content, store=active_store):
                return render(request, "site/v3/v3_forgot_password.html", {"sent": True})
            else:
                messages.error(request, "فشل إرسال البريد الإلكتروني. يرجى المحاولة لاحقاً.")
        else:
            messages.error(request, "البريد الإلكتروني غير مسجل لدينا.")
    return render(request, "site/v3/v3_forgot_password.html")

def v3_reset_password_view(request):
    token = request.GET.get("token") or request.POST.get("token")
    uid = request.GET.get("uid") or request.POST.get("uid")
    if not token or not uid:
        messages.error(request, "رابط استعادة كلمة المرور غير مكتمل أو منتهي الصلاحية.")
        return render(request, "site/v3/v3_reset_password.html", {"token_invalid": True})
    user = User.all_objects.filter(id=uid).first()
    from django.contrib.auth.tokens import default_token_generator
    if not user or not default_token_generator.check_token(user, token):
        messages.error(request, "رابط إعادة التعيين غير صالح أو انتهت صلاحيته، يمكنك طلب رابط جديد خلال ثوانٍ.")
        return render(request, "site/v3/v3_reset_password.html", {"token_invalid": True})
    error_msg = None
    if request.method == "POST":
        p1 = (request.POST.get("password") or "").strip()
        p2 = (request.POST.get("confirm_password") or "").strip()
        errors = []
        if not p1:
            errors.append("يرجى إدخال كلمة المرور الجديدة.")
        elif len(p1) < 8:
            errors.append("كلمة المرور قصيرة جداً، يجب أن تتكون من 8 خانات على الأقل.")
        
        if not p2:
            errors.append("يرجى تأكيد كلمة المرور الجديدة.")
        elif p1 and p1 != p2:
            errors.append("كلمات المرور غير متطابقة، يرجى التأكد من تطابق كلمة المرور وتأكيدها.")
        
        if not errors:
            user.set_password(p1)
            user.email_verified = True
            user.save(update_fields=["password", "email_verified"])
            login(request, user, backend='apps.stores.auth_backend.TenantModelBackend')
            messages.success(request, "تم تغيير كلمة المرور بنجاح. تم تسجيل دخولك تلقائياً.")
            return redirect("dashboard")
        else:
            error_msg = " | ".join(errors)
            for err in errors:
                messages.error(request, err)
    return render(request, "site/v3/v3_reset_password.html", {"user_email": user.email, "token": token, "uid": uid, "error_msg": error_msg})

@login_required
def v3_logout_view(request):
    logout(request)
    return redirect("site_login")

@login_required
def resend_verification(request):
    if request.user.email_verified:
        messages.info(request, "بريدك الإلكتروني موثق بالفعل.")
        return redirect("dashboard")
    
    from apps.accounts.services import send_verification_otp
    try:
        if send_verification_otp(request.user):
            messages.success(request, "تم إعادة إرسال رمز التحقق إلى بريدك الإلكتروني.")
            return redirect("site_verify_otp")
        else:
            messages.error(request, "فشل إرسال الرمز. يرجى المحاولة مرة أخرى لاحقاً.")
    except Exception as e:
        messages.error(request, f"خطأ: {str(e)}")
        
    return redirect("dashboard")
def email_verify(request, uidb64, token): return redirect("site_login")

# ==========================================
# --- USER VIEWS (V3) ---
# ==========================================

def dashboard(request):
    sso_token = (request.GET.get("sso_token") or "").strip()
    if sso_token and not request.user.is_authenticated:
        try:
            from django.core import signing
            from django.contrib.auth import get_user_model
            from apps.common.tenant_utils import bypass_tenant_filter
            data = signing.loads(sso_token, salt="raqamiyat_app_sso", max_age=900)
            UserModel = get_user_model()
            with bypass_tenant_filter():
                sso_user = UserModel.all_objects.filter(id=data.get("uid"), is_active=True).first()
            if sso_user:
                sso_user.backend = "apps.stores.auth_backend.TenantModelBackend"
                login(request, sso_user, backend="apps.stores.auth_backend.TenantModelBackend")
                active_store = getattr(request, "store", None)
                request.session["session_scope"] = str(active_store.pk) if active_store else "main"
                request.session["last_activity"] = timezone.now().timestamp()
                if request.session.session_key:
                    try:
                        sso_user.last_session_key = request.session.session_key
                        sso_user.save(update_fields=["last_session_key"])
                    except Exception:
                        pass
                messages.success(request, "تم تسجيل الدخول في تطبيق رقميات بنجاح ⚡")
                return redirect("dashboard")
        except Exception as exc:
            logger.warning("Dashboard SSO token exchange failed: %s", exc)

    if not request.user.is_authenticated:
        from urllib.parse import quote
        return redirect(f"/auth/login/?next={quote(request.get_full_path())}")

    print(f"[dashboard VIEW DEBUG] User: {request.user}, is_authenticated: {request.user.is_authenticated}")
    # Multi-Tenant: Order.objects uses TenantManager, so it filters by store automatically.
    # On main site (store=None): returns orders where store=None (platform orders).
    # On store tenant: returns only that store's orders for this customer.
    wallet = get_or_create_wallet(request.user)
    active_store = getattr(request, 'store', None)

    # Handle store management actions on main platform
    if request.method == "POST" and not active_store:
        action = request.POST.get("action")
        store_id = request.POST.get("store_id")
        
        from apps.stores.models import Store, SubscriptionPlan
        from apps.common.tenant_utils import bypass_tenant_filter
        
        with bypass_tenant_filter():
            store = Store.unfiltered.filter(id=store_id, owner=request.user).first()
            
        if store:
            if action == "renew_store":
                success = store.renew_subscription()
                if success:
                    messages.success(request, f"تم تجديد اشتراك متجر '{store.name}' بنجاح.")
                else:
                    messages.error(request, f"فشل تجديد الاشتراك. يرجى التحقق من رصيد محفظتك.")
            
            elif action == "toggle_auto_renew":
                store.auto_renew = not store.auto_renew
                store.save()
                messages.success(request, f"تم {'تفعيل' if store.auto_renew else 'إلغاء تفعيل'} التجديد التلقائي لمتجر '{store.name}' بنجاح.")
                
            elif action == "change_billing_cycle":
                cycle = request.POST.get("billing_cycle")
                if cycle in ["monthly", "yearly"]:
                    store.billing_cycle = cycle
                    store.save()
                    messages.success(request, f"تم تغيير دورة دفع متجر '{store.name}' إلى: {'سنوي' if cycle == 'yearly' else 'شهري'}.")
                else:
                    messages.error(request, "دورة الدفع المحددة غير صالحة.")
                    
            elif action == "change_plan":
                plan_id = request.POST.get("plan_id")
                plan = SubscriptionPlan.objects.filter(id=plan_id, is_active=True).first()
                if plan:
                    store.subscription_plan = plan
                    store.save()
                    messages.success(request, f"تم تغيير باقة متجر '{store.name}' إلى: {plan.name}.")
                else:
                    messages.error(request, "الباقة المحددة غير صالحة.")
                    
            return redirect("dashboard")

    # Orders filtered by current tenant context automatically
    digital_deliveries = Order.objects.filter(
        customer=request.user, status=Order.Status.COMPLETED, is_delivery_read=False
    ).exclude(fulfillment_data={})
    recent_orders = Order.objects.filter(customer=request.user).order_by('-created_at')[:5]

    ctx = {
        "wallet": wallet,
        "digital_deliveries": digital_deliveries,
        "orders": recent_orders,
        "notifications": Notification.objects.filter(user=request.user, is_read=False)[:5],
    }

    if not active_store:
        # Main platform: show deposits, withdrawals, KYC, and owned stores
        from apps.stores.models import Store, SubscriptionPlan
        from apps.common.tenant_utils import bypass_tenant_filter
        ctx["recent_deposits"] = DepositRequest.objects.filter(user=request.user).order_by('-created_at')[:5]
        ctx["recent_withdrawals"] = WithdrawalRequest.objects.filter(user=request.user).order_by('-created_at')[:5]
        ctx["kyc_request"] = KYCRequest.objects.filter(user=request.user).first()
        with bypass_tenant_filter():
            ctx["user_stores"] = list(Store.unfiltered.filter(owner=request.user))
        ctx["deposits"] = ctx["recent_deposits"]
        ctx["withdrawals"] = ctx["recent_withdrawals"]
        ctx["plans"] = list(SubscriptionPlan.objects.filter(is_active=True).order_by("price_monthly"))
    else:
        # Store tenant: no deposits/withdrawals/KYC in store context
        ctx["recent_deposits"] = []
        ctx["recent_withdrawals"] = []
        ctx["kyc_request"] = None
        ctx["user_stores"] = []
        ctx["deposits"] = []
        ctx["withdrawals"] = []

    return render(request, "site/v3/v3_dashboard.html", ctx)

@login_required
def wallet_page(request):
    from django.db.models import Sum
    from apps.payments.models import DepositRequest, WithdrawalRequest
    from apps.wallets.models import RechargeCard
    
    request.user.reset_daily_limits_if_needed()
    wallet = Wallet.objects.filter(user=request.user).select_related("currency").first() or get_or_create_wallet(request.user)
    
    # Calculate totals
    total_deposited = DepositRequest.objects.filter(
        user=request.user, 
        status=DepositRequest.Status.COMPLETED, 
        is_verified=True
    ).aggregate(total=Sum('wallet_amount'))['total'] or Decimal("0.00")
    
    total_withdrawn = WithdrawalRequest.objects.filter(
        user=request.user, 
        status=WithdrawalRequest.Status.COMPLETED, 
        is_verified=True
    ).aggregate(total=Sum('wallet_amount'))['total'] or Decimal("0.00")

    total_recharged = RechargeCard.objects.filter(
        redeemed_by=request.user,
        status=RechargeCard.Status.REDEEMED
    ).aggregate(total=Sum('amount'))['total'] or Decimal("0.00")
    
    show_all = request.GET.get("show_all") == "1"
    ledger_entries = wallet.ledger_entries.all()
    if not show_all:
        ledger_entries = ledger_entries[:20]

    recent_deposits = (
        DepositRequest.objects.filter(
            user=request.user,
            status=DepositRequest.Status.COMPLETED,
        )
        .select_related("payment_method", "currency")
        .order_by("-created_at")[:15]
    )

    return render(request, "site/wallet.html", {
        "wallet": wallet, 
        "ledger_entries": ledger_entries,
        "recent_deposits": recent_deposits,
        "show_all": show_all,
        "total_deposited": total_deposited,
        "total_withdrawn": total_withdrawn,
        "total_recharged": total_recharged,
        "total_added": total_deposited + total_recharged
    })

@login_required
def orders_list(request):
    # Multi-Tenant: Order.objects filtered by TenantManager automatically.
    # On store tenant: returns only orders placed within that store.
    from django.db.models import Q
    pending_api_orders = Order.objects.filter(
        customer=request.user,
        status__in=[Order.Status.PROCESSING, Order.Status.PENDING]
    ).filter(
        Q(api_order_uuid__isnull=False) | Q(api_order_id__isnull=False) | Q(provider_orders__isnull=False)
    ).distinct()
    
    if pending_api_orders.exists():
        try:
            from apps.orders.sync_service import sync_single_order_status
            for p_order in pending_api_orders[:5]:
                sync_single_order_status(p_order, actor=None, note_prefix="تحديث تلقائي")
        except Exception:
            pass

    orders = Order.objects.filter(customer=request.user).prefetch_related('items__variant__product').order_by('-created_at')
    return render(request, "site/orders_list.html", {"orders": orders})

@login_required
def order_detail(request, pk):
    # Multi-Tenant: filtered by customer + TenantManager (store context)
    order = get_object_or_404(
        Order.objects.filter(customer=request.user).prefetch_related('items__variant__product', 'logs'),
        pk=pk
    )
    
    # Allow customer to cancel unpaid pending order
    if request.method == "POST" and request.POST.get("action") == "cancel_order":
        if order.status == Order.Status.PENDING and not order.is_paid:
            order.status = Order.Status.CANCELLED
            order.admin_note = "تم إلغاء الطلب المعلق من قبل العميل."
            order.save(update_fields=["status", "admin_note", "updated_at"])
            OrderLog.objects.create(
                order=order,
                status=Order.Status.CANCELLED,
                note="قام العميل بإلغاء الطلب المعلق.",
                created_by=request.user,
            )
            messages.success(request, "تم إلغاء طلبك بنجاح.")
            return redirect("dashboard_orders")
        else:
            messages.error(request, "لا يمكن إلغاء هذا الطلب لأنه ليس في حالة الانتظار.")
            return redirect("dashboard_order_detail", pk=order.id)

    # Allow customer to submit refund request
    if request.method == "POST" and request.POST.get("action") == "request_refund":
        reason = request.POST.get("refund_reason", "").strip()
        if not reason:
            messages.error(request, "يرجى كتابة سبب طلب استرداد الأموال لتتمكن الإدارة من معالجته.")
            return redirect("dashboard_order_detail", pk=order.id)

        meta = dict(order.metadata or {})
        if meta.get("refund_requested"):
            messages.info(request, "تم تقديم طلب استرداد لهذا الطلب مسبقاً، وهو قيد المراجعة والمعالجة من قبل الإدارة.")
            return redirect("dashboard_order_detail", pk=order.id)

        if order.status in (Order.Status.REFUNDED, Order.Status.CANCELLED):
            messages.error(request, "لا يمكن تقديم طلب استرداد لطلب تم إلغاؤه أو استرداده مسبقاً.")
            return redirect("dashboard_order_detail", pk=order.id)

        meta["refund_requested"] = True
        meta["refund_reason"] = reason
        meta["refund_requested_at"] = timezone.now().isoformat()
        meta["refund_status"] = "pending"
        order.metadata = meta
        order.save(update_fields=["metadata", "updated_at"])

        OrderLog.objects.create(
            order=order,
            status=order.status,
            note=f"قام العميل بطلب استرداد الأموال. السبب: {reason}",
            created_by=request.user,
        )

        try:
            from apps.notifications.services import notify_staff
            notify_staff(
                title=f"طلب استرداد أموال جديد - طلب #{order.number}",
                body=f"قام العميل {order.customer.email} بطلب استرداد الأموال للطلب #{order.number}. السبب: {reason}",
                action_url=f"/control/orders/{order.id}/",
                category="orders",
            )
        except Exception:
            pass

        messages.success(request, "تم تقديم طلب استرداد الأموال بنجاح! سيتم فحص طلبك وإعادة المبلغ مباشرة إلى وسيلة الدفع المستخدمة فور الموافقة.")
        return redirect("dashboard_order_detail", pk=order.id)

    # Reconcile ShamCash status cleanly (checks local Webhook DB first; single getBillInfo only after >=10m)
    if order.status in (Order.Status.PENDING, Order.Status.CANCELLED) and isinstance(order.metadata, dict):
        gw_prov = (order.metadata.get("payment_provider") or order.metadata.get("payment_gateway") or "").lower()
        if gw_prov in ("sham_cash", "shamcash"):
            try:
                from apps.payments.views_shamcash import reconcile_shamcash_order_if_overdue
                reconcile_shamcash_order_if_overdue(order, force=False)
                order.refresh_from_db()
            except Exception:
                pass

    # Auto-refresh status from provider if order is still pending or processing
    if order.status in (Order.Status.PROCESSING, Order.Status.PENDING) and (order.api_order_uuid or order.api_order_id or order.provider_orders.exists()):
        try:
            from apps.orders.sync_service import sync_single_order_status
            _, order, _ = sync_single_order_status(order, actor=None, note_prefix="تحديث تلقائي")
        except Exception:
            pass

    if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.GET.get('format') == 'json':
        from apps.site.templatetags.site_tags import clean_fulfillment_items
        fulfillment = dict(clean_fulfillment_items(order.fulfillment_data))
        return JsonResponse({
            "id": str(order.id),
            "number": str(order.number),
            "status": order.status,
            "status_display": order.get_status_display(),
            "api_order_id": order.api_order_id or "",
            "fulfillment": fulfillment,
            "server_responses": order.get_server_responses(),
            "is_terminal": order.status in (Order.Status.COMPLETED, Order.Status.CANCELLED, Order.Status.REFUNDED),
            "order_url": reverse('dashboard_order_detail', kwargs={'pk': order.id})
        })

    return render(request, "site/order_detail.html", {"order": order})

@login_required
def order_invoice(request, pk):
    from apps.payments.models import PaymentGatewayIntegration, PaymentMethod
    from apps.common.tenant_utils import bypass_tenant_filter
    qs = Order.all_objects.prefetch_related('items__variant__product')
    if not (request.user.is_staff or request.user.is_superuser):
        qs = qs.filter(customer=request.user)
    order = get_object_or_404(qs, pk=pk)

    order_meta = order.metadata if isinstance(order.metadata, dict) else {}
    provider_code = (order_meta.get("payment_provider") or order_meta.get("payment_gateway") or "").lower().strip()
    provider_title = "محفظة رقميات"
    provider_logo = None

    if provider_code:
        if provider_code in ("shamcash", "sham_cash"):
            provider_code = "sham_cash"
            provider_title = "شام كاش (ShamCash)"
        elif provider_code in ("direct_paymera", "paymera"):
            provider_code = "paymera"
            provider_title = "بيميرا (Paymera)"
        with bypass_tenant_filter():
            for gw in PaymentGatewayIntegration.all_objects.filter(provider=provider_code).order_by("-is_active", "-id"):
                if gw.name and not any(ch in gw.name for ch in ['\ufffd', '?']):
                    provider_title = gw.name
                if gw.logo_url:
                    provider_logo = gw.logo_url
                    break

    return render(request, "site/order_invoice.html", {
        "order": order,
        "provider_title": provider_title,
        "provider_logo": provider_logo,
    })

from django.contrib.auth.hashers import make_password, check_password as check_password_hash

# ... (rest of imports)

@login_required
def transfer_page(request):
    from apps.wallets.services import execute_p2p_transfer
    from django.core.exceptions import ValidationError
    from apps.common.models import SiteFeatureFlag
    
    if not SiteFeatureFlag.is_feature_enabled("feature_p2p_transfers"):
        messages.error(request, "⚠️ خدمة التحويل بين المستخدمين غير متاحة وفق نطاق الأنشطة التجارية المرخصة للمنصة (تجارة المعدات والبرمجيات بالجملة).")
        return redirect("dashboard")
        
    wallet = get_or_create_wallet(request.user)
    
    if request.method == "POST":
        recipient_uid = request.POST.get("recipient_uid")
        amount = Decimal(request.POST.get("amount", "0"))
        note = request.POST.get("note", "")
        
        active_store = getattr(request, 'store', None) or request.user.store
        recipient = User.objects.filter(public_uuid=recipient_uid, store=active_store).first()
        if not recipient:
            messages.error(request, "المستلم غير موجود أو لا ينتمي لهذا المتجر.")
            return redirect("dashboard_transfer")
            
        try:
            transfer = execute_p2p_transfer(
                sender=request.user,
                recipient=recipient,
                amount=amount,
                currency=wallet.currency,
                note=note
            )
            messages.success(request, f"تم تحويل {transfer.net_amount} {transfer.currency.code} إلى {recipient.display_name} بنجاح.")
            return redirect("dashboard_transfer_history")
        except ValidationError as e:
            messages.error(request, str(e.message) if hasattr(e, 'message') else str(e))
            
    # Calculate limits in USD
    from apps.accounts.models import KYCSettings
    settings_obj = KYCSettings.get_settings()
    limit_usd = request.user.custom_p2p_transfer_limit if request.user.has_custom_limits and request.user.custom_p2p_transfer_limit else (settings_obj.verified_transfer_limit if request.user.is_kyc_verified else settings_obj.unverified_transfer_limit)
    
    # Calculate sent transfers today in USD
    from django.db.models import Sum
    from apps.wallets.models import BalanceTransfer
    from django.utils import timezone
    today_start = timezone.localtime(timezone.now()).replace(hour=0, minute=0, second=0, microsecond=0)
    sent_transfers_today = BalanceTransfer.objects.filter(
        sender=request.user,
        status=BalanceTransfer.Status.COMPLETED,
        created_at__gte=today_start
    )
    daily_usage_usd = Decimal("0.00")
    for tr in sent_transfers_today:
        daily_usage_usd += tr.currency.to_base(tr.amount, "withdraw")
        
    remaining_limit_usd = max(Decimal("0.00"), limit_usd - daily_usage_usd)
    
    # Convert limits/usage to the active wallet currency for UI rendering
    limit_wallet = wallet.currency.from_base(limit_usd, "withdraw")
    remaining_wallet = wallet.currency.from_base(remaining_limit_usd, "withdraw")
    daily_usage_wallet = wallet.currency.from_base(daily_usage_usd, "withdraw")

    return render(request, "site/v3/v3_transfer.html", {
        "wallet": wallet,
        "settings": settings_obj,
        "fee_percent": settings_obj.transfer_fee_percent,
        "preferred_currency": request.user.preferred_currency or wallet.currency,
        "currencies": Currency.objects.filter(is_active=True),
        "limit_usd": limit_usd,
        "remaining_limit_usd": remaining_limit_usd,
        "daily_limit": limit_wallet,
        "remaining_limit": remaining_wallet,
        "daily_usage": daily_usage_wallet,
    })

@login_required
def transfer_history(request):
    from apps.wallets.models import BalanceTransfer
    sent = BalanceTransfer.objects.filter(sender=request.user).order_by('-created_at')
    received = BalanceTransfer.objects.filter(recipient=request.user).order_by('-created_at')
    return render(request, "site/v3/v3_transfer_history.html", {
        "sent_transfers": sent,
        "received_transfers": received
    })

@login_required
def deposits(request):
    # ── Maintenance Mode Check ──────────────────────────────────────────
    from apps.common.models import SiteMaintenanceMode, SiteFeatureFlag
    if not SiteFeatureFlag.is_feature_enabled("feature_deposits", store=getattr(request, "store", None)):
        messages.error(request, "⚠️ خدمة شحن الرصيد والإيداع غير مفعلة حالياً.")
        return redirect("dashboard_wallet")

    _maint = SiteMaintenanceMode.get_settings()
    if not _maint.deposits_enabled:
        messages.error(request, f"⚠️ خدمة الإيداع موقوفة مؤقتاً. {_maint.maintenance_message}")
        return redirect("dashboard")

    if request.method == "POST":
        method_id = request.POST.get("payment_method")
        currency_id = request.POST.get("currency")
        amount_str = request.POST.get("amount", "0")
        proof_image = request.FILES.get("proof_image")
        
        # Validation & Gateway Auto-Resolution
        current_store = getattr(request, "store", None)
        gw_store_filter = {"store": current_store} if current_store else {"store__isnull": True}
        if method_id:
            from apps.payments.models import PaymentGatewayIntegration
            from apps.common.tenant_utils import bypass_tenant_filter
            with bypass_tenant_filter():
                if str(method_id).startswith("gateway:"):
                    gw_val = str(method_id).split(":", 1)[1]
                    gw_obj = PaymentGatewayIntegration.all_objects.filter(pk=gw_val, is_active=True, **gw_store_filter).first() or PaymentGatewayIntegration.all_objects.filter(provider=gw_val, is_active=True, **gw_store_filter).first()
                    if gw_obj:
                        pm = PaymentMethod.all_objects.filter(gateway=gw_obj, is_active=True, **gw_store_filter).first()
                        if pm:
                            method_id = str(pm.id)
                elif str(method_id) in ("sham_cash", "shamcash", "direct_sham_cash"):
                    gw_obj = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.SHAM_CASH, is_active=True, **gw_store_filter).first()
                    if gw_obj:
                        pm = PaymentMethod.all_objects.filter(gateway=gw_obj, is_active=True, **gw_store_filter).first()
                        if pm:
                            method_id = str(pm.id)
                elif str(method_id) in ("mtn_pay", "mtn", "direct_mtn_pay"):
                    gw_obj = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.MTN_PAY, is_active=True, **gw_store_filter).first()
                    if gw_obj:
                        pm = PaymentMethod.all_objects.filter(gateway=gw_obj, is_active=True, **gw_store_filter).first()
                        if pm:
                            method_id = str(pm.id)
                elif str(method_id) in ("syriatel_cash", "syriatel", "direct_syriatel_cash"):
                    gw_obj = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.SYRIATEL_CASH, is_active=True, **gw_store_filter).first()
                    if gw_obj:
                        pm = PaymentMethod.all_objects.filter(gateway=gw_obj, is_active=True, **gw_store_filter).first()
                        if pm:
                            method_id = str(pm.id)
                elif str(method_id) in ("paymera", "direct_paymera"):
                    gw_obj = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.PAYMERA, is_active=True, **gw_store_filter).first()
                    if gw_obj:
                        pm = PaymentMethod.all_objects.filter(gateway=gw_obj, is_active=True, **gw_store_filter).first()
                        if pm:
                            method_id = str(pm.id)

        if not method_id:
            messages.error(request, "يرجى اختيار وسيلة الدفع أو الشحن.")
            return redirect("dashboard_deposits")
            
        method = PaymentMethod.all_objects.filter(id=method_id, is_active=True, can_deposit=True, **gw_store_filter).first()
        if not method:
            messages.error(request, "وسيلة الدفع المحددة غير متاحة لهذا المتجر.")
            return redirect("dashboard_deposits")

        if method.gateway and method.gateway.is_temporarily_unavailable:
            messages.error(request, method.gateway.unavailable_message)
            return redirect("dashboard_deposits")
        if method.is_maintenance_mode:
            messages.error(request, f"وسيلة الدفع {method.name} قيد الصيانة حالياً، تم إيقاف الإيداع مؤقتاً.")
            return redirect("dashboard_deposits")
        
        # KYC Check (Task 9)
        if method.requires_kyc and not request.user.is_kyc_verified:
            messages.error(request, "هذه الوسيلة تتطلب توثيق الحساب (KYC) أولاً.")
            return redirect("dashboard_deposits")
            
        currency = None
        if currency_id:
            try:
                currency = Currency.all_objects.filter(id=currency_id, is_active=True).first()
            except Exception:
                pass
            if not currency:
                currency = Currency.all_objects.filter(code__iexact=str(currency_id).strip(), is_active=True).first()
        if not currency:
            currency = method.supported_currencies.filter(is_active=True).first() or Currency.all_objects.filter(code="USD", is_active=True).first()
        
        # Security check: Do not mutate supported_currencies from customer request

        try:
            amount = Decimal(amount_str)
            if amount <= 0: raise ValueError()
        except:
            messages.error(request, "يرجى إدخال مبلغ صحيح.")
            return redirect("dashboard_deposits")

        if method.gateway and method.gateway.provider == "mtn_pay":
            if currency.code.upper() == "SYP":
                mtn_syp_amount = amount
            else:
                syp_curr = Currency.all_objects.filter(code__iexact="SYP", is_active=True).first()
                base_usd = currency.to_base(amount, "deposit")
                mtn_syp_amount = syp_curr.from_base(base_usd, "deposit") if syp_curr else amount
            if mtn_syp_amount < Decimal("1") or mtn_syp_amount > Decimal("50000"):
                messages.error(request, "الحد اليومي للشراء والإيداع عبر كاش موبايل هو 50,000 ليرة سورية (من 1 ل.س إلى 50,000 ل.س).")
                return redirect("dashboard_deposits")
        elif method.gateway and method.gateway.provider == "syriatel_cash" and not method.is_unlimited:
            if currency.code.upper() == "SYP":
                syr_syp_amount = amount
            else:
                syp_curr = Currency.all_objects.filter(code__iexact="SYP", is_active=True).first()
                base_usd = currency.to_base(amount, "deposit")
                syr_syp_amount = syp_curr.from_base(base_usd, "deposit") if syp_curr else amount
            if syr_syp_amount < Decimal("1") or syr_syp_amount > Decimal("50000"):
                messages.error(request, "تم تجاوز الحد اليومي المسموح به (50,000 ليرة سورية يومياً).")
                return redirect("dashboard_deposits")

        # --- Task 2 & 3: Limit Checks ---
        amount_in_usd = currency.to_base(amount, "deposit")
        min_allowed, max_allowed = method.get_effective_deposit_limits(user=request.user, currency=currency)
        if amount < min_allowed:
            messages.error(request, f"الحد الأدنى للإيداع عبر {method.name} هو {min_allowed:,.2f} {currency.code}.")
            return redirect("dashboard_deposits")
        if amount > max_allowed:
            messages.error(request, f"الحد الأقصى المتاح لك عبر {method.name} هو {max_allowed:,.2f} {currency.code} (وفق حدود الوسيلة وحدود حسابك).")
            return redirect("dashboard_deposits")

        # 1. User Daily Limit
        request.user.reset_daily_limits_if_needed()
        if request.user.daily_deposit_usage + amount_in_usd > request.user.daily_deposit_limit:
            messages.error(request, f"لقد تجاوزت حد الإيداع اليومي المسموح لك ({request.user.daily_deposit_limit} USD). المتبقي لك اليوم: {max(0, request.user.daily_deposit_limit - request.user.daily_deposit_usage):,.2f} USD")
            return redirect("dashboard_deposits")
            
        # 2. Method Daily & Monthly Limits (skipped if is_unlimited=True)
        method.reset_daily_limits_if_needed()
        if not method.is_unlimited:
            if method.daily_deposit_limit > 0 and method.daily_deposit_usage + amount_in_usd > method.daily_deposit_limit:
                messages.error(request, "عذراً، هذه الوسيلة وصلت للحد الأقصى للإيداعات اليومية. يرجى المحاولة غداً أو استخدام وسيلة أخرى.")
                return redirect("dashboard_deposits")
            if method.monthly_deposit_limit > 0 and method.monthly_deposit_usage + amount_in_usd > method.monthly_deposit_limit:
                messages.error(request, "عذراً، هذه الوسيلة وصلت للحد الأقصى للإيداعات الشهرية. يرجى المحاولة الشهر القادم أو استخدام وسيلة أخرى.")
                return redirect("dashboard_deposits")
            
        # 3. Global Cap (Task 5)
        if method.global_deposit_cap > 0 and method.global_deposit_usage + amount_in_usd > method.global_deposit_cap:
            messages.error(request, "عذراً، هذه الوسيلة غير متوفرة حالياً لتجاوزها الحد الإجمالي المسموح به.")
            return redirect("dashboard_deposits")

        # Extract metadata from custom fields
        metadata = {}
        schema = method.deposit_form_schema
        customer_note = request.POST.get("customer_note") or request.POST.get("note") or request.POST.get("ملاحظة") or ""
        
        for field in schema.get("fields", []) if isinstance(schema, dict) else []:
            field_name = field.get("name") or field.get("id") or field.get("key") or field.get("label")
            
            if field.get("type") == "image":
                val_file = request.FILES.get(f"custom_{field_name}")
                if val_file:
                    from django.core.files.storage import default_storage
                    path = default_storage.save(f"deposit-proofs/metadata/{val_file.name}", val_file)
                    val = f"{settings.MEDIA_URL}{path}"
                else:
                    val = ""
            else:
                val = request.POST.get(f"custom_{field_name}")

            if field.get("required") and not val:
                messages.error(request, f"الحقل {field.get('label')} مطلوب.")
                return redirect("dashboard_deposits")
            metadata[field_name] = val
            
            field_label = field.get("label", "").lower()
            field_name_lower = field_name.lower()
            is_note_field = False
            for note_keyword in ("customer_note", "note", "notes", "ملاحظة", "ملاحظات", "ملاحظة العميل", "حقل ملاحظة", "الرسالة", "message"):
                if note_keyword in field_label or note_keyword in field_name_lower:
                    is_note_field = True
                    break
            if is_note_field and val:
                customer_note = val

        # Create the request (unverified first)
        with transaction.atomic():
            deposit = DepositRequest.objects.create(
                user=request.user,
                store=getattr(request, "store", None),
                payment_method=method,
                currency=currency,
                amount=amount,
                proof_image=proof_image,
                metadata=metadata,
                customer_note=customer_note,
                status=DepositRequest.Status.PENDING,
                is_verified=False
            )
            # Task 2 & 3: Increment Usage
            request.user.add_deposit_usage(amount_in_usd)
            method.add_deposit_usage(amount_in_usd)

            # Log pending activity safely
            try:
                ActivityLog.objects.create(user=request.user, action="deposit_requested", description=f"Requested {amount} {currency.code} via {method.name}")
            except:
                pass

        # Automated Payment Gateway Check (e.g. Paymera)
        if method.gateway and method.gateway.is_active:
            from apps.payments.gateways import gateway_for, PaymentGatewayError
            try:
                gw = gateway_for(method.gateway)
                gw_res = gw.create_payment(deposit, request=request)
                redirect_url = gw_res.get("url")
                if redirect_url:
                    if gw.code == "sham_cash":
                        from apps.payments.views_shamcash import resolve_shamcash_client_redirect_url
                        redirect_url = resolve_shamcash_client_redirect_url(request, redirect_url)
                    messages.info(request, "جارٍ تحويلك إلى بوابة الدفع الآمنة لإتمام العملية...")
                    return redirect(redirect_url)
            except PaymentGatewayError as gw_err:
                import logging
                logging.getLogger(__name__).error(f"Gateway error for deposit {deposit.id}: {gw_err}")
                messages.error(request, f"حدث خطأ أثناء الاتصال ببوابة الدفع: {gw_err}")
                deposit.status = DepositRequest.Status.REJECTED
                deposit.admin_note = f"Gateway error: {gw_err}"
                deposit.save(update_fields=["status", "admin_note"])
                return redirect("dashboard_deposits")

        # AFTER creation: Check if verification is needed
        if v3_init_verification(request, request.user, "deposit"):
            # If no security method enabled, auto-verify
            deposit.is_verified = True
            deposit.save(update_fields=["is_verified"])
            
            # Notify user about the request submission ONLY if verified
            send_financial_notification(
                user=request.user,
                title="تم استلام طلب الإيداع",
                body=f"تم استلام طلب الإيداع الخاص بك رقم {deposit.id} بقيمة {deposit.amount} {deposit.currency.code}. سيتم مراجعته من قبل الإدارة قريباً."
            )
            from apps.notifications.services import notify_staff
            notify_staff(
                title="طلب إيداع جديد",
                body=f"قام {request.user.email} بتقديم طلب إيداع بقيمة {deposit.amount} {deposit.currency.code}",
                action_url=f"/control/deposits/{deposit.id}/",
                category='admin_new_deposit'
            )
            messages.success(request, "تم تقديم طلب الإيداع بنجاح.")

            return redirect("dashboard_deposits")
        else:
            # Save request ID in session for verification callback
            request.session["v3_pending_action_id"] = str(deposit.id)
            messages.info(request, "يرجى التحقق لإكمال الطلب.")
            methods = request.session.get("v3_auth_methods", [])
            return v3_redirect_to_verification(request, methods)

    # Task 9: Show active deposit methods (gateways first, deduplicated, current store + platform)
    from apps.common.tenant_utils import bypass_tenant_filter
    with bypass_tenant_filter():
        try:
            from apps.payments.models import PaymentGatewayIntegration
            PaymentGatewayIntegration.sync_all_active_gateways()
        except Exception:
            pass
        current_store = getattr(request, 'store', None)
        # Strict tenant isolation: sub-stores see ONLY their own explicitly enabled payment methods
        filter_kwargs = {'is_active': True, 'can_deposit': True}
        if current_store:
            base_methods = PaymentMethod.all_objects.filter(
                store=current_store,
                **filter_kwargs
            ).exclude(name__iexact='TestPM').select_related('gateway', 'store')
        else:
            base_methods = PaymentMethod.all_objects.filter(
                store__isnull=True,
                **filter_kwargs
            ).exclude(name__iexact='TestPM').select_related('gateway', 'store')

        seen_gw_providers = set()
        deduped_methods = []
        for m in base_methods:
            if m.gateway and m.gateway.is_active:
                if m.gateway.provider in seen_gw_providers:
                    continue
                seen_gw_providers.add(m.gateway.provider)
            deduped_methods.append(m)

        def _deposit_method_priority(m):
            if not m.gateway or not m.gateway.is_active:
                return 99
            if m.gateway.provider == 'sham_cash':
                return 0
            if m.gateway.provider == 'paymera':
                return 1
            if m.gateway.provider == 'mtn_pay':
                return 2
            if m.gateway.provider == 'syriatel_cash':
                return 3
            return 4

        deduped_methods.sort(key=_deposit_method_priority)
        methods = deduped_methods

        import json
        methods_data = {}
        for m in methods:
            is_gw = bool(m.gateway and m.gateway.is_active)
            gw_provider = m.gateway.provider if m.gateway else ""
            if gw_provider == "sham_cash":
                display_name = "شام كاش (ShamCash)"
            elif gw_provider == "paymera":
                display_name = "بيميرا (Paymera)"
            elif gw_provider == "mtn_pay":
                display_name = "Cash Mobile"
            elif gw_provider == "syriatel_cash":
                display_name = "سيريتل كاش (Syriatel Cash)"
            else:
                display_name = m.name

            syp_curr_dep = Currency.all_objects.filter(code__iexact="SYP", is_active=True).first()
            supported_curr_objs = [syp_curr_dep] if syp_curr_dep else list(m.supported_currencies.all())
            currencies_list = []
            for c in supported_curr_objs:
                if not c:
                    continue
                c_min, c_max = m.get_effective_deposit_limits(user=request.user, currency=c)
                currencies_list.append({
                    "id": str(c.id),
                    "code": str(c.code).upper(),
                    "symbol": str(c.symbol or "ل.س"),
                    "name": str(c.name),
                    "min": float(c_min),
                    "max": float(c_max),
                })

            if currencies_list:
                first_c = currencies_list[0]
            else:
                syp_fallback = Currency.all_objects.filter(code__iexact="SYP").first() or Currency.all_objects.filter(code="USD").first()
                fb_min, fb_max = m.get_effective_deposit_limits(user=request.user, currency=syp_fallback)
                first_c = {
                    "id": str(syp_fallback.id) if syp_fallback else "",
                    "code": "SYP",
                    "symbol": "ل.س",
                    "name": "الليرة السورية",
                    "min": float(fb_min),
                    "max": float(fb_max),
                }

            methods_data[str(m.id)] = {
                "id": str(m.id),
                "name": display_name,
                "isGateway": is_gw,
                "gatewayProvider": gw_provider,
                "isUnlimited": bool(m.is_unlimited),
                "currencyId": first_c["id"],
                "currencyCode": first_c["code"],
                "currencySymbol": first_c["symbol"],
                "min": first_c["min"],
                "max": first_c["max"],
                "fee": 0,
                "instructions": m.deposit_instructions or "",
                "currencies": currencies_list,
            }

        methods_json = json.dumps(methods_data)
        has_manual = any(not (m.gateway and m.gateway.is_active) for m in methods)

    from apps.accounts.models import KYCSettings
    settings_obj = KYCSettings.get_settings()
    quick_amounts_data = settings_obj.get_quick_amounts()
    quick_amounts_json = json.dumps(quick_amounts_data)

    syp_currency = Currency.objects.filter(code="SYP", is_active=True).first() or Currency.all_objects.filter(code="SYP", is_active=True).first()
    syp_rate = float(syp_currency.buy_rate if syp_currency and syp_currency.buy_rate else 15000.0)

    return render(request, "site/v3/v3_deposits.html", {
        "payment_methods": methods, 
        "methods_json": methods_json,
        "quick_amounts_json": quick_amounts_json,
        "syp_rate": syp_rate,
        "auto_deduct_debt_on_deposit": getattr(settings_obj, "auto_deduct_debt_on_deposit", True),
        "has_manual_methods": has_manual,
        "requests": DepositRequest.objects.filter(user=request.user, is_verified=True).order_by('-created_at'),
        "daily_limit": request.user.daily_deposit_limit,
        "remaining_limit": request.user.remaining_deposit_limit,
        "kyc_request": KYCRequest.objects.filter(user=request.user).order_by('-created_at').first(),
    })

@login_required
def withdrawals(request):
    # ── Maintenance & Feature Flag Check ───────────────────────────────
    from apps.common.models import SiteMaintenanceMode, SiteFeatureFlag
    if not SiteFeatureFlag.is_feature_enabled("feature_withdrawals", store=getattr(request, "store", None)):
        messages.error(request, "⚠️ خدمة سحب الأرباح والرصيد غير مفعلة حالياً.")
        return redirect("dashboard_wallet")

    _maint = SiteMaintenanceMode.get_settings()
    if not _maint.withdrawals_enabled:
        messages.error(request, f"⚠️ خدمة السحب موقوفة مؤقتاً. {_maint.maintenance_message}")
        return redirect("dashboard_wallet")

    if request.method == "POST":
        method_id = request.POST.get("payment_method")
        currency_id = request.POST.get("currency")
        amount_str = request.POST.get("amount", "0")
        
        if not method_id or not currency_id:
            messages.error(request, "بيانات ناقصة.")
            return redirect("dashboard_withdrawals")

        method = get_object_or_404(PaymentMethod, id=method_id, is_active=True, can_withdraw=True)
        
        # Task 9: KYC Check
        if method.requires_kyc and not request.user.is_kyc_verified:
            messages.error(request, "هذه الوسيلة تتطلب توثيق الحساب (KYC) أولاً.")
            return redirect("dashboard_withdrawals")

        currency = get_object_or_404(Currency, id=currency_id, is_active=True)
        
        if not method.supported_currencies.filter(id=currency.id).exists():
            messages.error(request, "العملة المختارة غير مدعومة.")
            return redirect("dashboard_withdrawals")

        try:
            amount = Decimal(amount_str)
            if amount <= 0: raise ValueError()
        except:
            messages.error(request, "مبلغ غير صحيح.")
            return redirect("dashboard_withdrawals")

        # Limit checks (pre-request)
        amount_in_usd = currency.to_base(amount, "withdraw")

        # 1. Method-specific transaction limits
        if amount_in_usd < method.withdrawal_min_amount:
            messages.error(request, f"الحد الأدنى للسحب عبر هذه الوسيلة هو {method.withdrawal_min_amount:,.2f} USD")
            return redirect("dashboard_withdrawals")
        
        if amount_in_usd > method.withdrawal_max_amount:
            messages.error(request, f"الحد الأقصى للسحب في العملية الواحدة عبر هذه الوسيلة هو {method.withdrawal_max_amount:,.2f} USD")
            return redirect("dashboard_withdrawals")

        # --- Task 2 & 3: Daily Limits ---
        # A) User Daily Limit
        request.user.reset_daily_limits_if_needed()
        if request.user.daily_withdrawal_usage + amount_in_usd > request.user.daily_withdrawal_limit:
            messages.error(request, f"لقد تجاوزت حد السحب اليومي المسموح لك ({request.user.daily_withdrawal_limit} USD). المتبقي لك اليوم: {max(0, request.user.daily_withdrawal_limit - request.user.daily_withdrawal_usage):,.2f} USD")
            return redirect("dashboard_withdrawals")

        # B) Method Daily Limit
        method.reset_daily_limits_if_needed()
        if method.daily_withdrawal_usage + amount_in_usd > method.daily_withdrawal_limit:
            messages.error(request, "عذراً، هذه الوسيلة وصلت للحد الأقصى للسحوبات اليومية. يرجى استخدام وسيلة أخرى.")
            return redirect("dashboard_withdrawals")

        # C) Priority/Custom Limits (Check if user has a smaller custom limit for this method)
        if request.user.has_custom_limits:
            user_custom = request.user.custom_payment_limits.get(str(method.id)) or request.user.custom_payment_limits.get(method.id.hex)
            if user_custom and user_custom.get('withdraw'):
                try:
                    custom_limit = Decimal(str(user_custom['withdraw']))
                    if amount_in_usd > custom_limit:
                         messages.error(request, f"عذراً، حد السحب المخصص لك لهذه الوسيلة هو {custom_limit:,.2f} USD")
                         return redirect("dashboard_withdrawals")
                except: pass

        # Extract payout details
        payout_details = {"dynamic": {}}
        schema = method.withdrawal_form_schema
        for field in schema.get("fields", []) if isinstance(schema, dict) else []:
            field_name = field.get("name") or field.get("id") or field.get("key") or field.get("label")
            
            if field.get("type") == "image":
                val_file = request.FILES.get(f"custom_{field_name}")
                if val_file:
                    # Save file manually to media/withdrawal-proofs/customer/
                    from django.core.files.storage import default_storage
                    path = default_storage.save(f"withdrawal-proofs/customer/{val_file.name}", val_file)
                    val = f"{settings.MEDIA_URL}{path}"
                else:
                    val = ""
            else:
                val = request.POST.get(f"custom_{field_name}")
            
            if field.get("required") and not val:
                messages.error(request, f"الحقل {field.get('label')} مطلوب.")
                return redirect("dashboard_withdrawals")
            payout_details["dynamic"][field_name] = val

        # Create unverified request
        try:
            with transaction.atomic():
                # Correctly convert the withdrawal amount to the wallet's currency (usually USD)
                # wallet_amount is the actual amount to be frozen from the balance
                wallet_amount = currency.to_base(amount, "withdraw")
                if request.user.wallet.currency.code != "USD":
                    wallet_amount = request.user.wallet.currency.from_base(wallet_amount, "withdraw")
                
                # Wallet check happens in freeze_funds
                freeze_funds(
                    request.user.wallet.id, 
                    wallet_amount, 
                    reference=f"with_req_{timezone.now().timestamp()}", 
                    reason=f"سحب {amount} {currency.code} عبر {method.name}"
                )
                
                withdrawal = WithdrawalRequest.objects.create(
                    user=request.user,
                    store=getattr(request, "store", None),
                    payment_method=method,
                    currency=currency,
                    amount=amount,
                    wallet_amount=wallet_amount, # Important: store the base amount
                    payout_details=payout_details,
                    status=WithdrawalRequest.Status.PENDING,
                    is_verified=False
                )
                # Increment Usage
                request.user.add_withdrawal_usage(amount_in_usd)
                method.add_withdrawal_usage(amount_in_usd)
            
            # Notify user about the request submission
            send_financial_notification(
                user=request.user,
                title="تم استلام طلب السحب",
                body=f"تم استلام طلب السحب الخاص بك رقم {withdrawal.id} بقيمة {withdrawal.amount} {withdrawal.currency.code}. سيتم مراجعته من قبل الإدارة قريباً."
            )
            from apps.notifications.services import notify_staff
            notify_staff(
                title="طلب سحب جديد",
                body=f"قام {request.user.email} بتقديم طلب سحب بقيمة {withdrawal.amount} {withdrawal.currency.code}",
                action_url=f"/control/withdrawals/{withdrawal.id}/",
                category='admin_new_withdrawal'
            )

        except Exception as e:
            messages.error(request, str(e))
            return redirect("dashboard_withdrawals")

        # AFTER creation: Verification
        if v3_init_verification(request, request.user, "withdraw"):
            withdrawal.is_verified = True
            withdrawal.save(update_fields=["is_verified"])
            
            # Notify user about the request submission ONLY if verified
            send_financial_notification(
                user=request.user,
                title="تم استلام طلب السحب",
                body=f"تم استلام طلب السحب الخاص بك رقم {withdrawal.id} بقيمة {withdrawal.amount} {withdrawal.currency.code}. سيتم مراجعته من قبل الإدارة قريباً."
            )
            messages.success(request, "تم تقديم طلب السحب بنجاح.")
            return redirect("dashboard_withdrawals")
        else:
            request.session["v3_pending_action_id"] = str(withdrawal.id)
            messages.info(request, "يرجى التحقق لإكمال طلب السحب.")
            methods = request.session.get("v3_auth_methods", [])
            return v3_redirect_to_verification(request, methods)

    # Task 9: Show all methods, KYC check handled in template/POST
    methods = PaymentMethod.objects.filter(is_active=True, can_withdraw=True)

    return render(request, "site/v3/v3_withdrawals.html", {
        "payment_methods": methods, 
        "requests": WithdrawalRequest.objects.filter(user=request.user, is_verified=True).order_by('-created_at'),
        "daily_limit": request.user.daily_withdrawal_limit,
        "remaining_limit": request.user.remaining_withdrawal_limit,
        "kyc_request": KYCRequest.objects.filter(user=request.user).order_by('-created_at').first(),
    })

@login_required
def kyc_request_view(request):
    existing = KYCRequest.objects.filter(user=request.user).first()
    if existing and existing.status in [KYCRequest.Status.PENDING, KYCRequest.Status.APPROVED]: 
        return render(request, "site/v3/v3_kyc_status.html", {"kyc": existing})

    form = KYCRequestForm(request.POST or None, request.FILES or None, instance=existing, user=request.user)
    if request.method == "POST":
        if form.is_valid():
            kyc = form.save(commit=False)
            kyc.user, kyc.status = request.user, KYCRequest.Status.PENDING
            
            # Save phone if provided in form
            if 'phone' in form.cleaned_data:
                request.user.phone = form.cleaned_data['phone']
                request.user.save(update_fields=['phone'])
                
            # Save password if provided in form (social users)
            if 'password' in form.cleaned_data:
                request.user.set_password(form.cleaned_data['password'])
                request.user.save()
                update_session_auth_hash(request, request.user) # Keep session active after password change

            kyc.save()
            from apps.notifications.services import notify_staff
            notify_staff(
                title="طلب توثيق جديد",
                body=f"مستخدم: {request.user.email}",
                action_url=f"/control/kyc/{kyc.id}/",
                category='admin_new_kyc'
            )
            
            # Send Email Notification to User
            from apps.accounts.services import send_kyc_status_email
            send_kyc_status_email(request.user, 'pending')
            
            messages.success(request, "تم تقديم الطلب."); return redirect("dashboard")
        else:
            messages.error(request, "يرجى تصحيح الأخطاء في النموذج أدناه.")
    
    return render(request, "site/v3/v3_kyc_form.html", {"form": form})

@login_required
def notifications_list(request):
    from apps.notifications.models import NotificationSetting
    from apps.site.forms import NotificationSettingForm
    from django.http import JsonResponse
    
    settings_obj, _ = NotificationSetting.objects.get_or_create(user=request.user)

    # Handle AJAX quick toggle
    if request.method == "POST" and (request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("ajax_toggle")):
        field = request.POST.get("field")
        val = request.POST.get("value")
        if field and hasattr(settings_obj, field):
            if field.startswith("admin_") and not request.user.is_platform_staff:
                return JsonResponse({"success": False, "error": "غير مصرح"}, status=403)
            bool_val = True if str(val).lower() in ("true", "1", "on") else False
            setattr(settings_obj, field, bool_val)
            settings_obj.save(update_fields=[field])
            return JsonResponse({"success": True, "field": field, "value": bool_val})
        return JsonResponse({"success": False, "error": "حقل غير صالح"}, status=400)

    # Handle standard POST form submit
    if request.method == "POST" and request.POST.get("save_notification_settings"):
        form = NotificationSettingForm(request.POST, instance=settings_obj, is_staff=request.user.is_platform_staff)
        if form.is_valid():
            form.save()
            messages.success(request, "تم حفظ تفضيلات الإشعارات بنجاح.")
            return redirect("notifications_list")
        else:
            messages.error(request, "يرجى التحقق من صحة الخيارات المدخلة.")

    form = NotificationSettingForm(instance=settings_obj, is_staff=request.user.is_platform_staff)
    notifications = Notification.objects.filter(user=request.user).order_by("-created_at")
    Notification.objects.filter(user=request.user, is_read=False).update(is_read=True, read_at=timezone.now())

    tab = request.GET.get("tab", "list")

    return render(request, "site/notifications_list.html", {
        "notifications": notifications,
        "settings": settings_obj,
        "form": form,
        "active_tab": tab,
    })

@login_required
def notification_settings(request):
    from apps.notifications.models import NotificationSetting
    from apps.site.forms import NotificationSettingForm
    from django.http import JsonResponse

    obj, _ = NotificationSetting.objects.get_or_create(user=request.user)

    # Handle AJAX quick toggle
    if request.method == "POST" and (request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("ajax_toggle")):
        field = request.POST.get("field")
        val = request.POST.get("value")
        if field and hasattr(obj, field):
            if field.startswith("admin_") and not request.user.is_platform_staff:
                return JsonResponse({"success": False, "error": "غير مصرح"}, status=403)
            bool_val = True if str(val).lower() in ("true", "1", "on") else False
            setattr(obj, field, bool_val)
            obj.save(update_fields=[field])
            return JsonResponse({"success": True, "field": field, "value": bool_val})
        return JsonResponse({"success": False, "error": "حقل غير صالح"}, status=400)

    form = NotificationSettingForm(request.POST or None, instance=obj, is_staff=request.user.is_platform_staff)
    if request.method == "POST" and form.is_valid():
        form.save()
        messages.success(request, "تم حفظ إعدادات الإشعارات بنجاح.")
        return redirect("notification_settings")
    return render(request, "site/v3/v3_notification_settings.html", {"form": form, "settings": obj})

@login_required
def v3_change_password_view(request):
    if not v3_init_verification(request, request.user, "settings"):
        return v3_security_redirect(request.session.get("v3_auth_methods", []))

    has_password = request.user.has_usable_password()
    form = ChangePasswordForm(request.POST or None, has_password=has_password)
    if request.method == "POST":
        if form.is_valid():
            success = False
            if not has_password:
                request.user.set_password(form.cleaned_data["new_password"])
                request.user.save()
                success = True
            elif request.user.check_password(form.cleaned_data["current_password"]):
                request.user.set_password(form.cleaned_data["new_password"])
                request.user.save()
                success = True
            else:
                messages.error(request, "كلمة المرور الحالية غير صحيحة.")

            if success:
                update_session_auth_hash(request, request.user)
                messages.success(request, "تم تعيين/تغيير كلمة المرور بنجاح.")
                return redirect("dashboard")
        else:
            for field, errors in form.errors.items():
                for error in errors:
                    messages.error(request, error)

    return render(request, "site/v3/v3_change_password.html", {
        "form": form,
        "has_password": has_password
    })
@login_required
def v3_change_email_view(request):
    if not v3_init_verification(request, request.user, "settings"):
        return v3_security_redirect(request.session.get("v3_auth_methods", []))
        
    if request.method == "POST":
        new_email = request.POST.get("new_email", "").lower().strip()
        if User.objects.filter(email=new_email).exists(): messages.error(request, "البريد الإلكتروني مستخدم بالفعل.")
        else:
            otp = v3_generate_otp(request.user, "email_change")
            if v3_send_otp_email(request.user, otp):
                request.session["v3_auth_uid"], request.session["v3_auth_purpose"] = str(request.user.id), "email_change"; request.session["v3_new_email"] = new_email
                return redirect("site_verify_otp")
            messages.error(request, "فشل إرسال الرمز.")
    return render(request, "site/v3/v3_change_email.html")

# ==========================================
# --- CATALOG & AJAX ---
# ==========================================

def get_category_with_descendants_ids(category_id):
    """
    Returns a set containing category_id and all its descendant category IDs
    using a single fast DB query and in-memory traversal.
    """
    if not category_id:
        return set()
    category_id_str = str(category_id).strip()
    if category_id_str.lower() in ("all", "none", "null", "undefined", ""):
        return set()
    import uuid
    try:
        uuid.UUID(category_id_str)
    except (ValueError, TypeError):
        return set()
    
    all_pairs = Category.objects.filter(is_active=True, is_publicly_visible=True).values_list("id", "parent_id")
    children_map = {}
    for cid, pid in all_pairs:
        if pid is not None:
            children_map.setdefault(str(pid), []).append(cid)
            children_map.setdefault(pid, []).append(cid)
            
    result = set()
    queue = [category_id]
    while queue:
        curr = queue.pop(0)
        result.add(curr)
        result.add(str(curr))
        try:
            result.add(int(curr))
        except (ValueError, TypeError):
            pass
            
        curr_key = str(curr)
        for child_id in children_map.get(curr_key, []):
            if child_id not in result and str(child_id) not in result:
                result.add(child_id)
                result.add(str(child_id))
                queue.append(child_id)
    return result


def annotate_category_counts(categories):
    """
    Computes total product counts for a list of categories (including subcategories)
    using only 1 single aggregation query for the entire category tree.
    """
    if not categories:
        return categories

    direct_counts = dict(
        Product.objects.filter(is_active=True, is_publicly_visible=True)
        .values("category_id")
        .annotate(c=Count("id"))
        .values_list("category_id", "c")
    )

    children_map = {}
    for cat in categories:
        if cat.parent_id:
            children_map.setdefault(cat.parent_id, []).append(cat.id)

    def get_total_count(cat_id, visited=None):
        if visited is None:
            visited = set()
        if cat_id in visited:
            return 0
        visited.add(cat_id)

        count = direct_counts.get(cat_id, 0)
        for child_id in children_map.get(cat_id, []):
            count += get_total_count(child_id, visited)
        return count

    for cat in categories:
        cat.product_count = get_total_count(cat.id)

    return categories


def home(request):
    from django.core.cache import cache

    store = getattr(request, 'store', None)
    cache_key = f"home_page_ctx_v6_{getattr(store, 'id', 'global')}"
    ctx = cache.get(cache_key)

    if ctx is None:
        all_cats = list(Category.objects.filter(is_active=True, is_publicly_visible=True).order_by("sort_order", "name"))
        annotate_category_counts(all_cats)

        # STRICT: Filter out empty categories with zero products
        active_categories = [cat for cat in all_cats if cat.product_count > 0]

        # STRICT: Filter out zero-price and inactive products from featured
        featured_qs = list(Product.objects.filter(
            is_active=True,
            is_publicly_visible=True,
            is_featured=True,
            variants__is_active=True,
            variants__price__gt=0,
        ).select_related("category").prefetch_related("variants").distinct()[:12])

        if len(featured_qs) < 8:
            existing_ids = [p.id for p in featured_qs]
            extra_products = list(Product.objects.filter(
                is_active=True,
                is_publicly_visible=True,
                variants__is_active=True,
                variants__price__gt=0,
            ).exclude(id__in=existing_ids).select_related("category").prefetch_related("variants").distinct()[:12 - len(featured_qs)])
            featured_products = featured_qs + extra_products
        else:
            featured_products = featured_qs

        sale_qs = list(Product.objects.filter(
            Q(is_sale=True) | Q(variants__is_sale=True),
            is_active=True,
            is_publicly_visible=True,
        ).select_related("category").prefetch_related("variants").distinct()[:6])

        if len(sale_qs) < 4:
            existing_ids = [p.id for p in sale_qs]
            extra_sales = list(Product.objects.filter(
                is_active=True, is_publicly_visible=True
            ).exclude(id__in=existing_ids).select_related("category").prefetch_related("variants")[:4 - len(sale_qs)])
            sale_products = sale_qs + extra_sales
        else:
            sale_products = sale_qs

        featured_ids = [p.id for p in featured_products]

        # Separate physical hardware products from digital services (avoiding duplicates with featured when possible)
        physical_products = list(Product.objects.filter(
            is_active=True,
            is_publicly_visible=True,
            product_type="physical",
            variants__is_active=True,
            variants__price__gt=0,
        ).exclude(id__in=featured_ids).select_related("category").prefetch_related("variants").distinct()[:8])
        if len(physical_products) < 4:
            physical_products = list(Product.objects.filter(
                is_active=True,
                is_publicly_visible=True,
                product_type="physical",
                variants__is_active=True,
                variants__price__gt=0,
            ).select_related("category").prefetch_related("variants").distinct()[:8])

        used_ids = set(featured_ids) | {p.id for p in physical_products}

        digital_products = list(Product.objects.filter(
            is_active=True,
            is_publicly_visible=True,
            product_type="digital",
            variants__is_active=True,
            variants__price__gt=0,
        ).exclude(id__in=used_ids).select_related("category").prefetch_related("variants").distinct()[:8])

        used_ids |= {p.id for p in digital_products}

        new_products = list(Product.objects.filter(
            is_active=True,
            is_publicly_visible=True,
            variants__is_active=True,
            variants__price__gt=0,
        ).exclude(id__in=used_ids).select_related("category").prefetch_related("variants").order_by("-created_at").distinct()[:8])

        # Top 8 most populated categories for clean, uncluttered homepage
        top_categories = sorted(active_categories, key=lambda c: getattr(c, 'product_count', 0), reverse=True)[:8]

        ctx = {
            "featured_products": featured_products[:8],
            "sale_products": sale_products,
            "physical_products": physical_products,
            "digital_products": digital_products,
            "new_products": new_products,
            "categories": active_categories,
            "top_categories": top_categories,
            "total_categories_count": len(active_categories),
            "spotlight_product": featured_products[0] if featured_products else None,
        }

        if not store:
            try:
                from apps.common.models import PlatformStatistic, Testimonial

                base_stats = {
                    "orders": Order.objects.count(),
                    "users": User.objects.count(),
                    "tickets": ChatRoom.objects.count(),
                    "deposits": DepositRequest.objects.filter(status=DepositRequest.Status.COMPLETED).count(),
                    "withdrawals": WithdrawalRequest.objects.filter(status=WithdrawalRequest.Status.COMPLETED).count(),
                    "products": Product.objects.filter(is_active=True, is_publicly_visible=True).count()
                }

                custom_stats_qs = PlatformStatistic.objects.filter(is_active=True).order_by('display_order')
                display_stats = []
                for stat in custom_stats_qs:
                    val = stat.value_override or 0
                    if stat.stat_type == PlatformStatistic.StatType.USERS:
                        val += base_stats['users']
                    elif stat.stat_type == PlatformStatistic.StatType.ORDERS:
                        val += base_stats['orders']
                    elif stat.stat_type == PlatformStatistic.StatType.DEPOSITS:
                        val += base_stats['deposits']
                    elif stat.stat_type == PlatformStatistic.StatType.WITHDRAWALS:
                        val += base_stats['withdrawals']
                    elif stat.stat_type == PlatformStatistic.StatType.PRODUCTS:
                        val += base_stats['products']

                    display_stats.append({
                        'label': stat.label,
                        'value': stat.string_value or f"{val}{stat.value_suffix or '+'}",
                        'icon_class': stat.icon_class or 'fas fa-star',
                        'stat_type': stat.stat_type
                    })

                testimonials = list(Testimonial.objects.filter(is_approved=True).order_by('-created_at')[:6])
                ctx["display_stats"] = display_stats
                ctx["testimonials"] = testimonials

                from apps.stores.models import Store
                from apps.common.tenant_utils import bypass_tenant_filter
                with bypass_tenant_filter():
                    platform_stores = list(Store.objects.filter(is_active=True, is_publicly_visible=True).order_by('-is_featured', 'display_order', 'name')[:8])
                ctx["platform_stores"] = platform_stores
            except Exception as e:
                logger.warning("Error computing platform stats or stores for home: %s", e)
                ctx["display_stats"] = []
                ctx["testimonials"] = []
                ctx["platform_stores"] = []

        cache.set(cache_key, ctx, 120)

    # Always hydrate live approved testimonials so newly approved reviews show immediately
    try:
        from apps.common.models import Testimonial
        ctx["testimonials"] = list(
            Testimonial.objects.filter(is_approved=True)
            .select_related("user")
            .order_by("-created_at")[:8]
        )
    except Exception:
        ctx.setdefault("testimonials", [])

    try:
        from apps.site.views_app_api import _build_dynamic_home_banners
        featured_payload = [
            {"id": str(p.id), "name": p.name, "image": (p.image.url if p.image else "")}
            for p in (ctx.get("featured_products") or [])[:4]
        ]
        ctx["home_rotating_banners"] = _build_dynamic_home_banners(
            store=store,
            featured_products=featured_payload,
        )[:4]
    except Exception:
        ctx["home_rotating_banners"] = []

    try:
        return render(request, "site/home.html", ctx)
    except Exception as e:
        logger.exception("Home view render error: %s", e)
        fallback_ctx = {
            "featured_products": list(Product.objects.filter(is_active=True, is_publicly_visible=True)[:8]),
            "sale_products": [],
            "categories": list(Category.objects.filter(is_active=True, is_publicly_visible=True)[:10]),
            "display_stats": [],
            "testimonials": [],
            "platform_stores": [],
        }
        return render(request, "site/home.html", fallback_ctx)


def visit_store(request, subdomain):
    """Direct transition handler for visiting a sub-store reliably."""
    from apps.common.tenant_utils import bypass_tenant_filter
    from apps.stores.models import Store
    with bypass_tenant_filter():
        target_store = Store.objects.filter(subdomain__iexact=subdomain, is_active=True).first()
        if not target_store:
            target_store = Store.objects.filter(id=subdomain, is_active=True).first() if len(str(subdomain)) == 36 else None

    if not target_store:
        messages.error(request, "المتجر المطلوب غير موجود أو غير نشط حالياً.")
        return redirect("stores_directory")

    if target_store.custom_domain:
        return redirect(f"https://{target_store.custom_domain}")

    # Set session so the sub-store opens seamlessly with its products & theme
    request.session["active_sub_store"] = target_store.subdomain
    return redirect(f"/?store={target_store.subdomain}")

def stores_directory(request):
    """Public directory of all independent stores hosted on Raqamiyat."""
    from apps.common.models import SiteFeatureFlag
    if not SiteFeatureFlag.is_feature_enabled("feature_sub_stores", store=getattr(request, "store", None)):
        messages.error(request, "⚠️ دليل المتاجر غير متاح حالياً.")
        return redirect("home")

    from apps.stores.models import Store
    from apps.catalog.models import Product
    from django.db.models import Q
    
    q = request.GET.get("q", "").strip()
    stores_qs = Store.objects.filter(is_active=True, is_publicly_visible=True)
    if q:
        stores_qs = stores_qs.filter(Q(name__icontains=q) | Q(description__icontains=q))
    
    stores = stores_qs.order_by("-is_featured", "display_order", "name")
    
    stores_data = []
    for s in stores:
        p_count = Product.all_objects.filter(store=s, is_active=True, is_publicly_visible=True).count()
        stores_data.append({
            "store": s,
            "product_count": p_count,
        })

    ctx = {
        "stores_data": stores_data,
        "search_query": q,
        "stores_count": len(stores_data),
    }
    return render(request, "site/stores_directory.html", ctx)


def catalog(request):
    store = getattr(request, "store", None)
    cat_id = request.GET.get("category")
    if cat_id:
        cat_id_clean = str(cat_id).strip().lower()
        if cat_id_clean in ("all", "none", "null", "undefined", ""):
            cat_id = None
        else:
            import uuid
            try:
                uuid.UUID(str(cat_id).strip())
            except (ValueError, TypeError):
                cat_id = None
    q = request.GET.get("q", "").strip()
    sort = request.GET.get("sort", "newest")
    cols = request.GET.get("cols", "2")

    # Default to showing ALL products directly so customers never have to click through extra pages
    view_type = request.GET.get("view") or "products"

    if store:
        all_cats = list(Category.objects.filter(store=store, is_active=True, is_publicly_visible=True).order_by("sort_order", "name"))
        base_products = Product.objects.filter(store=store, is_active=True, is_publicly_visible=True).select_related("category").prefetch_related("variants")
    else:
        all_cats = list(Category.objects.filter(store__isnull=True, is_active=True, is_publicly_visible=True).order_by("sort_order", "name"))
        base_products = Product.objects.filter(store__isnull=True, is_active=True, is_publicly_visible=True).select_related("category").prefetch_related("variants")
        if not base_products.exists():
            all_cats = list(Category.objects.filter(is_active=True, is_publicly_visible=True).order_by("sort_order", "name"))
            base_products = Product.objects.filter(is_active=True, is_publicly_visible=True).select_related("category").prefetch_related("variants")

    annotate_category_counts(all_cats)
    all_cats = [c for c in all_cats if getattr(c, "product_count", 0) > 0]
    all_products_count = base_products.distinct().count()

    selected_category = None
    subcategories = []
    parent_category = None

    products = base_products

    if cat_id:
        descendant_ids = get_category_with_descendants_ids(cat_id)
        products = products.filter(category_id__in=descendant_ids)
        selected_category = next((c for c in all_cats if str(c.id) == str(cat_id)), None)
        if selected_category:
            subcategories = [c for c in all_cats if c.parent_id == selected_category.id]
            if selected_category.parent_id:
                parent_category = next((c for c in all_cats if c.id == selected_category.parent_id), None)
                if not subcategories and parent_category:
                    subcategories = [c for c in all_cats if c.parent_id == parent_category.id]
        view_type = "products"

    if q:
        if q.lower() == "all":
            view_type = "products"
        else:
            q_filter = (
                Q(name__icontains=q) |
                Q(description__icontains=q) |
                Q(variants__name__icontains=q) |
                Q(category__name__icontains=q)
            )
            for w in q.split():
                if len(w) > 1:
                    q_filter |= Q(name__icontains=w) | Q(variants__name__icontains=w)
            products = products.filter(q_filter).distinct()
            view_type = "products"

    product_type_filter = request.GET.get("type", "").strip()
    in_stock_filter = request.GET.get("in_stock", "").strip()
    min_price_str = request.GET.get("min_price", "").strip()
    max_price_str = request.GET.get("max_price", "").strip()

    if product_type_filter in ("physical", "digital"):
        products = products.filter(product_type=product_type_filter)
        view_type = "products"

    if in_stock_filter == "1":
        products = products.filter(is_out_of_stock=False)

    if min_price_str:
        try:
            min_p = Decimal(min_price_str)
            if min_p >= 0:
                products = products.filter(variants__price__gte=min_p).distinct()
        except Exception:
            pass

    if max_price_str:
        try:
            max_p = Decimal(max_price_str)
            if max_p > 0:
                products = products.filter(variants__price__lte=max_p).distinct()
        except Exception:
            pass

    if sort == "price_low":
        products = products.order_by("variants__price", "id")
    elif sort == "price_high":
        products = products.order_by("-variants__price", "id")
    elif sort == "newest":
        products = products.order_by("-created_at", "sort_order", "name")
    elif sort == "random":
        products = products.order_by("?")
    else:
        products = products.order_by("sort_order", "name")

    total_products_count = products.distinct().count()

    PAGE_SIZE = 1000
    start_param = request.GET.get("start") or request.GET.get("product_num")
    page_param = request.GET.get("page")

    total_pages = max(1, ((total_products_count - 1) // PAGE_SIZE) + 1) if total_products_count > 0 else 1

    if total_products_count > 0:
        if start_param:
            try:
                start_num = int(start_param)
            except (ValueError, TypeError):
                start_num = 1
            start_num = max(1, min(start_num, total_products_count))
        elif page_param:
            try:
                page_num = int(page_param)
            except (ValueError, TypeError):
                page_num = 1
            page_num = max(1, min(page_num, total_pages))
            start_num = (page_num - 1) * PAGE_SIZE + 1
        else:
            start_num = 1

        end_num = min(start_num + PAGE_SIZE - 1, total_products_count)
        offset = start_num - 1
        current_products = list(products.distinct()[offset:offset + PAGE_SIZE])
    else:
        start_num = 0
        end_num = 0
        current_products = []

    # Attach 1-based catalog index to each product
    for i, p in enumerate(current_products, start=start_num):
        p.catalog_index = i

    has_previous = start_num > 1
    has_next = end_num < total_products_count
    prev_start = max(1, start_num - PAGE_SIZE) if has_previous else 1
    next_start = (end_num + 1) if has_next else total_products_count
    current_page_num = ((start_num - 1) // PAGE_SIZE) + 1 if total_products_count > 0 else 1

    class CustomCatalogPage(list):
        def __init__(self, items, start, end, total, page_num, total_pgs, has_prev, has_nxt, p_start, n_start):
            super().__init__(items)
            self.object_list = items
            self.start_num = start
            self.end_num = end
            self.total = total
            self.number = page_num
            self.has_other_pages = total > PAGE_SIZE
            self.has_previous = has_prev
            self.has_next = has_nxt
            self.prev_start = p_start
            self.next_start = n_start
            self.previous_page_number = max(1, page_num - 1)
            self.next_page_number = min(total_pgs, page_num + 1)
            self.paginator = type('PaginatorStub', (), {
                'num_pages': total_pgs,
                'count': total,
                'page_range': range(1, total_pgs + 1)
            })()

        def start_index(self):
            return self.start_num

        def end_index(self):
            return self.end_num

    page_obj = CustomCatalogPage(
        items=current_products,
        start=start_num,
        end=end_num,
        total=total_products_count,
        page_num=current_page_num,
        total_pgs=total_pages,
        has_prev=has_previous,
        has_nxt=has_next,
        p_start=prev_start,
        n_start=next_start
    )

    ctx = {
        "categories": all_cats,
        "subcategories": subcategories,
        "selected_category": selected_category,
        "parent_category": parent_category,
        "page_obj": page_obj,
        "products": current_products,
        "total_products_count": total_products_count,
        "all_products_count": all_products_count,
        "start_num": start_num,
        "end_num": end_num,
        "prev_start": prev_start,
        "next_start": next_start,
        "active_category": cat_id,
        "query": q,
        "sort": sort,
        "view_type": view_type,
        "cols": cols,
        "product_type_filter": product_type_filter,
        "in_stock_filter": in_stock_filter,
        "min_price": min_price_str,
        "max_price": max_price_str,
        "suggestion_form": ProductSuggestionForm(),
    }
    return render(request, "site/catalog.html", ctx)

def _user_eligible_product_order(user, product):
    """Return the latest qualifying paid/confirmed Order containing `product` for verified-buyer reviews."""
    if not user or not user.is_authenticated or not product:
        return None
    eligible_statuses = [
        Order.Status.PROCESSING,
        Order.Status.SHIPPED,
        Order.Status.DELIVERED,
        Order.Status.COMPLETED,
    ]
    return (
        Order.all_objects.filter(
            customer=user,
            status__in=eligible_statuses,
            items__variant__product=product,
        )
        .order_by("-created_at")
        .first()
    )


def _clear_reviews_showcase_caches():
    try:
        from django.core.cache import cache
        cache.delete("site_home_ctx_main")
        cache.delete("api_app_home_feed_v7_main")
    except Exception:
        pass


@login_required
def site_submit_testimonial(request):
    form = TestimonialForm(request.POST or None)
    if request.method == "POST" and form.is_valid():
        t = form.save(commit=False)
        t.user = request.user
        t.is_approved = False
        t.moderation_status = "pending"
        t.save()
        _clear_reviews_showcase_caches()
        messages.success(request, "شكراً لتقييمك! تم استلام تقييمك لمنصة رقميات وسيظهر بعد مراجعة الإدارة.")
        return redirect("home")
    return render(request, "site/v3/v3_submit_testimonial.html", {"form": form})


@login_required
@require_POST
def site_submit_product_review(request, pk):
    from apps.catalog.models import ProductReview
    product = get_object_or_404(Product.all_objects, pk=pk, is_active=True)
    qualifying_order = _user_eligible_product_order(request.user, product)
    if not qualifying_order:
        messages.error(request, "يمكن فقط للعملاء الذين اشتروا هذا المنتج تقييمه بعد تأكيد الطلب.")
        return redirect("product_detail", pk=product.id)

    try:
        rating_val = int(request.POST.get("rating", 0))
    except (TypeError, ValueError):
        rating_val = 0
    comment_val = (request.POST.get("comment") or "").strip()

    if rating_val < 1 or rating_val > 5:
        messages.error(request, "يرجى اختيار تقييم صحيح من 1 إلى 5 نجوم.")
        return redirect("product_detail", pk=product.id)
    if len(comment_val) < 5:
        messages.error(request, "يرجى كتابة وصف مختصر لتجربتك مع المنتج (5 أحرف على الأقل).")
        return redirect("product_detail", pk=product.id)

    ProductReview.objects.update_or_create(
        product=product,
        user=request.user,
        defaults={
            "order": qualifying_order,
            "rating": rating_val,
            "comment": comment_val[:1200],
            "status": ProductReview.Status.PENDING,
            "reviewed_at": None,
            "reviewed_by": None,
        },
    )
    _clear_reviews_showcase_caches()
    messages.success(request, "شكراً لتقييمك! تم إرسال تقييمك للمنتج وسينشر فور موافقة الإدارة.")
    return redirect("product_detail", pk=product.id)


@support_required
def control_testimonials_list(request):
    from apps.catalog.models import ProductReview
    from apps.common.models import Testimonial

    active_tab = (request.GET.get("tab") or "products").strip().lower()
    if active_tab not in ("products", "platform"):
        active_tab = "products"
    status_filter = (request.GET.get("status") or "pending").strip().lower()
    if status_filter not in ("pending", "approved", "rejected", "all"):
        status_filter = "pending"

    prod_qs = ProductReview.objects.all().select_related("product", "user", "order").order_by("-created_at")
    plat_qs = Testimonial.objects.all().select_related("user").order_by("-created_at")
    if request.store:
        prod_qs = prod_qs.filter(product__store=request.store)
        plat_qs = plat_qs.filter(user__store=request.store)

    prod_pending_count = prod_qs.filter(status="pending").count()
    plat_pending_count = plat_qs.filter(moderation_status="pending").count()

    if status_filter != "all":
        prod_qs = prod_qs.filter(status=status_filter)
        plat_qs = plat_qs.filter(moderation_status=status_filter)

    return render(
        request,
        "site/control_testimonials_list.html",
        {
            "active_tab": active_tab,
            "status_filter": status_filter,
            "product_reviews": prod_qs[:150],
            "testimonials": plat_qs[:150],
            "prod_pending_count": prod_pending_count,
            "plat_pending_count": plat_pending_count,
            "prod_total_count": ProductReview.objects.count(),
            "plat_total_count": Testimonial.objects.count(),
        },
    )


@support_required
@require_POST
def control_testimonial_moderate(request, pk):
    from apps.common.models import Testimonial

    if request.store:
        t = get_object_or_404(Testimonial, pk=pk, user__store=request.store)
    else:
        t = get_object_or_404(Testimonial, pk=pk)
    action = (request.POST.get("action") or "").strip().lower()
    back_status = (request.POST.get("back_status") or "pending").strip()

    if action == "approve":
        t.moderation_status = Testimonial.ModerationStatus.APPROVED
        t.is_approved = True
        if "admin_reply" in request.POST:
            t.admin_reply = (request.POST.get("admin_reply") or "").strip()
        t.save()
        _clear_reviews_showcase_caches()
        messages.success(request, "تمت الموافقة على تقييم المنصة ونشره للعملاء.")
    elif action in ("reject", "unapprove"):
        t.moderation_status = Testimonial.ModerationStatus.REJECTED
        t.is_approved = False
        if "admin_reply" in request.POST:
            t.admin_reply = (request.POST.get("admin_reply") or "").strip()
        t.save()
        _clear_reviews_showcase_caches()
        messages.info(request, "تم رفض التقييم وإخفاؤه من العرض العام.")
    elif action == "delete":
        t.delete()
        _clear_reviews_showcase_caches()
        messages.warning(request, "تم حذف التقييم نهائياً.")
    elif action == "update_reply":
        t.admin_reply = (request.POST.get("admin_reply") or "").strip()
        t.save()
        _clear_reviews_showcase_caches()
        messages.success(request, "تم تحديث رد الإدارة بنجاح.")

    return redirect(f"{reverse('control_testimonials_list')}?tab=platform&status={back_status}")


@support_required
@require_POST
def control_product_review_moderate(request, pk):
    from apps.catalog.models import ProductReview

    if request.store:
        rev = get_object_or_404(ProductReview, pk=pk, product__store=request.store)
    else:
        rev = get_object_or_404(ProductReview, pk=pk)
    action = (request.POST.get("action") or "").strip().lower()
    back_status = (request.POST.get("back_status") or "pending").strip()

    if action == "approve":
        rev.status = ProductReview.Status.APPROVED
        rev.admin_note = (request.POST.get("admin_note") or rev.admin_note or "").strip()
        rev.reviewed_at = timezone.now()
        rev.reviewed_by = request.user
        rev.save()
        _clear_reviews_showcase_caches()
        messages.success(request, f"تمت الموافقة على تقييم المنتج «{rev.product.name}» ونشره.")
    elif action == "reject":
        rev.status = ProductReview.Status.REJECTED
        rev.admin_note = (request.POST.get("admin_note") or rev.admin_note or "").strip()
        rev.reviewed_at = timezone.now()
        rev.reviewed_by = request.user
        rev.save()
        _clear_reviews_showcase_caches()
        messages.info(request, f"تم رفض تقييم المنتج «{rev.product.name}».")
    elif action == "delete":
        rev.delete()
        _clear_reviews_showcase_caches()
        messages.warning(request, "تم حذف تقييم المنتج نهائياً.")
    elif action == "update_note":
        rev.admin_note = (request.POST.get("admin_note") or "").strip()
        rev.save(update_fields=["admin_note", "updated_at"])
        _clear_reviews_showcase_caches()
        messages.success(request, "تم حفظ ملاحظة ورد الإدارة على التقييم.")

    return redirect(f"{reverse('control_testimonials_list')}?tab=products&status={back_status}")

@admin_required
def control_stats_list(request):
    from apps.common.models import PlatformStatistic
    return render(request, "site/control_stats_list.html", {"stats": PlatformStatistic.objects.all()})

@admin_required
def control_stat_create(request):
    form = PlatformStatisticForm(request.POST or None)
    if request.method == "POST" and form.is_valid():
        form.save()
        return redirect("control_stats_list")
    return render(request, "site/control_stat_form.html", {"form": form})

@admin_required
def control_stat_edit(request, pk):
    from apps.common.models import PlatformStatistic
    s = get_object_or_404(PlatformStatistic, pk=pk)
    form = PlatformStatisticForm(request.POST or None, instance=s)
    if request.method == "POST" and form.is_valid():
        form.save()
        return redirect("control_stats_list")
    return render(request, "site/control_stat_form.html", {"form": form, "stat": s})

@admin_required
def control_stat_delete(request, pk):
    from apps.common.models import PlatformStatistic
    get_object_or_404(PlatformStatistic, pk=pk).delete()
    return redirect("control_stats_list")

def v3_check_sp_grace_period(request):
    """
    Checks if the user has verified their security password or performed any 
    security verification in the last 5 minutes.
    """
    # Check both specific SP verification and global action verification
    keys = ["v3_sp_verified_at", "v3_action_verified_at"]
    for key in keys:
        last_verified = request.session.get(key)
        if last_verified:
            try:
                from django.utils.dateparse import parse_datetime
                dt = parse_datetime(last_verified)
                if not dt: # Try ISO format if parse_datetime fails
                    from datetime import datetime
                    dt = datetime.fromisoformat(last_verified)
                
                if dt and (timezone.now() - dt).total_seconds() < 300: # 5 minutes
                    return True
            except: pass
    return False

@login_required
def v3_security_triggers_view(request):
    if not v3_init_verification(request, request.user, "settings"):
        return v3_security_redirect(request.session.get("v3_auth_methods", []))
        
    user = request.user
    sp_verified = v3_check_sp_grace_period(request)

    if request.method == "POST":
        action = request.POST.get("action")
        
        # 1. Unlock Settings (Verify SP and start grace period)
        if action == "unlock_settings":
            sp = request.POST.get("security_password")
            from django.contrib.auth.hashers import check_password
            if not user.security_password or not check_password(sp, user.security_password):
                messages.error(request, "كلمة مرور الحماية غير صحيحة.")
            else:
                request.session["v3_sp_verified_at"] = timezone.now().isoformat()
                messages.success(request, "تم فتح قفل الإعدادات لمدة 5 دقائق.")
            return redirect("site_security_triggers")

        # 2. Update Security Password Logic
        if action == "update_security_password":
            current_sp = request.POST.get("current_security_password")
            new_sp = request.POST.get("new_security_password")
            confirm_sp = request.POST.get("confirm_security_password")
            from django.contrib.auth.hashers import make_password, check_password
            
            # If already has one, verify it
            if user.security_password:
                if not check_password(current_sp, user.security_password):
                    messages.error(request, "كلمة مرور الحماية الحالية غير صحيحة.")
                    return redirect("site_security_triggers")
            
            if new_sp and new_sp == confirm_sp:
                if len(new_sp) < 4:
                    messages.error(request, "كلمة المرور يجب أن تكون 4 خانات على الأقل.")
                else:
                    user.security_password = make_password(new_sp)
                    user.security_password_enabled = True
                    user.save()
                    request.session["v3_sp_verified_at"] = timezone.now().isoformat()
                    messages.success(request, "تم تعيين كلمة مرور الحماية بنجاح.")
            else:
                messages.error(request, "كلمات المرور غير متطابقة.")
            return redirect("site_security_triggers")

        # 3. Toggle Protection
        if action == "toggle_protection":
            sp = request.POST.get("security_password")
            from django.contrib.auth.hashers import check_password
            if not user.security_password or not check_password(sp, user.security_password):
                messages.error(request, "كلمة مرور الحماية غير صحيحة.")
            else:
                user.security_password_enabled = not user.security_password_enabled
                user.save()
                messages.success(request, f"تم {'تفعيل' if user.security_password_enabled else 'إيقاف'} حماية الإعدادات.")
            return redirect("site_security_triggers")

        # 4. Update Triggers (Requires SP or Grace Period if enabled)
        if user.security_password_enabled and not sp_verified:
            sp = request.POST.get("security_password_verify")
            from django.contrib.auth.hashers import check_password
            if not sp or not check_password(sp, user.security_password):
                messages.error(request, "يرجى إدخال كلمة مرور الحماية لتغيير هذه الإعدادات.")
                return redirect("site_security_triggers")
            request.session["v3_sp_verified_at"] = timezone.now().isoformat()

        user.security_login_method = request.POST.get("login_method")
        user.security_deposit_method = request.POST.get("deposit_method")
        user.security_purchase_method = request.POST.get("purchase_method")
        user.security_withdraw_method = request.POST.get("withdraw_method")
        user.save(); messages.success(request, "تم تحديث إعدادات الأمان بنجاح."); return redirect("site_security_triggers")
        
    return render(request, "site/v3/v3_security_triggers.html", {"sp_verified": sp_verified})

def _save_checkout_prefs(request, prefs_data: dict) -> None:
    """Persist user's latest shipping location, recipient/delegate & preferred payment method in session."""
    try:
        current = dict(request.session.get("rq_checkout_prefs") or {})
        for key in (
            "shipping_governorate", "shipping_area", "shipping_area_manual",
            "shipping_address", "shipping_street", "shipping_building",
            "shipping_floor", "shipping_notes", "shipping_lat", "shipping_lng",
            "shipping_map_url", "shipping_name", "shipping_phone",
            "shipping_delegate_name", "shipping_alt_phone", "payment_method",
        ):
            val = str(prefs_data.get(key) or "").strip()
            if val:
                current[key] = val
            elif key in ("shipping_delegate_name", "shipping_alt_phone", "shipping_area_manual") and key in prefs_data:
                current[key] = ""
        request.session["rq_checkout_prefs"] = current
        request.session.modified = True
    except Exception:
        pass


def _get_checkout_prefs(request) -> dict:
    """Return user's saved checkout preferences (from session or most recent order metadata)."""
    prefs = dict(request.session.get("rq_checkout_prefs") or {})
    user = getattr(request, "user", None)
    if user and getattr(user, "is_authenticated", False):
        if not prefs.get("shipping_name"):
            prefs["shipping_name"] = (getattr(user, "display_name", "") or "").strip()
        if not prefs.get("shipping_phone"):
            prefs["shipping_phone"] = (getattr(user, "phone_number", "") or getattr(user, "phone", "") or "").strip()
        if not prefs.get("shipping_governorate") or not prefs.get("shipping_map_url"):
            try:
                from apps.orders.models import Order
                last_ord = Order.objects.filter(customer=user).order_by("-created_at").only(
                    "shipping_name", "shipping_phone", "shipping_address", "metadata"
                ).first()
                if last_ord:
                    meta = last_ord.metadata if isinstance(last_ord.metadata, dict) else {}
                    for k in (
                        "shipping_governorate", "shipping_area", "shipping_street",
                        "shipping_building", "shipping_floor", "shipping_notes",
                        "shipping_lat", "shipping_lng", "shipping_map_url",
                        "shipping_delegate_name", "shipping_alt_phone", "shipping_address",
                    ):
                        if not prefs.get(k) and meta.get(k):
                            prefs[k] = str(meta.get(k) or "").strip()
                    if not prefs.get("shipping_name") and last_ord.shipping_name:
                        prefs["shipping_name"] = str(last_ord.shipping_name).strip()
                    if not prefs.get("shipping_phone") and last_ord.shipping_phone:
                        prefs["shipping_phone"] = str(last_ord.shipping_phone).strip()
            except Exception:
                pass
    return prefs


def _resolve_web_shipping_and_save(request, post_data):
    """Unified website shipping parser, fee calculator, metadata builder & preference saver."""
    from decimal import Decimal
    from apps.accounts.models import KYCSettings
    from apps.orders.syria_shipping import compute_delivery_shipping_details

    shipping_name = (post_data.get("shipping_name") or "").strip()
    shipping_delegate = (post_data.get("shipping_delegate_name") or "").strip()
    shipping_phone = (post_data.get("shipping_phone") or "").strip()
    shipping_alt_phone = (post_data.get("shipping_alt_phone") or "").strip()
    shipping_gov = (post_data.get("shipping_governorate") or "").strip()
    raw_area = (post_data.get("shipping_area") or "").strip()
    manual_area = (post_data.get("shipping_area_manual") or "").strip()
    shipping_area = manual_area if (raw_area == "__manual__" or (not raw_area and manual_area)) else raw_area
    shipping_street = (post_data.get("shipping_street") or "").strip()
    shipping_building = (post_data.get("shipping_building") or "").strip()
    shipping_floor = (post_data.get("shipping_floor") or "").strip()
    shipping_notes = (post_data.get("shipping_notes") or "").strip()
    shipping_address_raw = (post_data.get("shipping_address") or "").strip()
    shipping_lat = (post_data.get("shipping_lat") or "").strip()
    shipping_lng = (post_data.get("shipping_lng") or "").strip()
    shipping_map_url = (post_data.get("shipping_map_url") or "").strip()
    if shipping_lat and shipping_lng and not shipping_map_url:
        shipping_map_url = f"https://www.google.com/maps?q={shipping_lat},{shipping_lng}"

    shipping_fee_usd = Decimal("0.00")
    canonical_gov = shipping_gov
    shipping_eta = ""
    shipping_fee_source = "governorate"
    if shipping_gov:
        try:
            saved_ov = KYCSettings.get_settings().governorate_shipping_fees
            shipping_fee_usd, canonical_gov, _, shipping_eta, shipping_fee_source = compute_delivery_shipping_details(
                shipping_gov, saved_overrides=saved_ov, area_raw=shipping_area
            )
        except Exception:
            shipping_fee_usd = Decimal("0.00")

    addr_parts = []
    if canonical_gov or shipping_area:
        addr_parts.append("سوريا")
    if canonical_gov:
        addr_parts.append(canonical_gov)
    if shipping_area:
        addr_parts.append(shipping_area)
    if shipping_address_raw:
        addr_parts.append(shipping_address_raw)
    if shipping_street:
        addr_parts.append(f"الشارع: {shipping_street}")
    if shipping_building:
        addr_parts.append(f"البناء: {shipping_building}")
    if shipping_floor:
        addr_parts.append(f"الطابق/المنزل: {shipping_floor}")
    if shipping_notes:
        addr_parts.append(f"ملاحظات: {shipping_notes}")
    shipping_address = " — ".join(addr_parts) if addr_parts else shipping_address_raw

    meta_out = {}
    if shipping_delegate:
        meta_out["shipping_delegate_name"] = shipping_delegate
    if shipping_alt_phone:
        meta_out["shipping_alt_phone"] = shipping_alt_phone
    if canonical_gov:
        meta_out["shipping_governorate"] = canonical_gov
    if shipping_area:
        meta_out["shipping_area"] = shipping_area
    if shipping_street:
        meta_out["shipping_street"] = shipping_street
    if shipping_building:
        meta_out["shipping_building"] = shipping_building
    if shipping_floor:
        meta_out["shipping_floor"] = shipping_floor
    if shipping_notes:
        meta_out["shipping_notes"] = shipping_notes
    if shipping_address_raw:
        meta_out["shipping_address"] = shipping_address_raw
    if shipping_lat and shipping_lng:
        meta_out["shipping_lat"] = shipping_lat
        meta_out["shipping_lng"] = shipping_lng
    if shipping_map_url:
        meta_out["shipping_map_url"] = shipping_map_url
    if shipping_eta:
        meta_out["shipping_eta"] = shipping_eta
    meta_out["shipping_fee_usd"] = float(shipping_fee_usd)
    meta_out["shipping_fee_source"] = shipping_fee_source

    _save_checkout_prefs(request, {
        "shipping_governorate": canonical_gov or shipping_gov,
        "shipping_area": shipping_area,
        "shipping_area_manual": manual_area if raw_area == "__manual__" else "",
        "shipping_address": shipping_address_raw,
        "shipping_street": shipping_street,
        "shipping_building": shipping_building,
        "shipping_floor": shipping_floor,
        "shipping_notes": shipping_notes,
        "shipping_lat": shipping_lat,
        "shipping_lng": shipping_lng,
        "shipping_map_url": shipping_map_url,
        "shipping_name": shipping_name,
        "shipping_phone": shipping_phone,
        "shipping_delegate_name": shipping_delegate,
        "shipping_alt_phone": shipping_alt_phone,
        "payment_method": (post_data.get("payment_method") or "").strip(),
    })

    return shipping_name, shipping_phone, shipping_address, shipping_fee_usd, meta_out


def product_detail(request, pk):
    from decimal import Decimal, ROUND_HALF_UP
    from django.http import Http404
    import uuid
    clean_pk = str(pk).strip()
    product = None
    is_inactive_product = False

    # 1. Numeric ID lookup
    if clean_pk.isdigit():
        product = Product.objects.filter(pk=int(clean_pk), is_active=True, is_publicly_visible=True).prefetch_related('variants').first()
        if not product:
            product = Product.all_objects.filter(pk=int(clean_pk), is_active=True, is_publicly_visible=True).prefetch_related('variants').first()

    # 2. Direct PK lookup (tenant-aware first, then all_objects)
    if not product:
        try:
            product = Product.objects.filter(pk=clean_pk, is_active=True, is_publicly_visible=True).prefetch_related('variants').first()
        except Exception:
            pass

    if not product:
        try:
            product = Product.all_objects.filter(pk=clean_pk, is_active=True, is_publicly_visible=True).prefetch_related('variants').first()
        except Exception:
            pass

    # 3. Normalized UUID lookup (handles UUIDs with or without hyphens)
    if not product:
        try:
            val_uuid = uuid.UUID(clean_pk)
            product = Product.objects.filter(pk=val_uuid, is_active=True, is_publicly_visible=True).prefetch_related('variants').first()
            if not product:
                product = Product.all_objects.filter(pk=val_uuid, is_active=True, is_publicly_visible=True).prefetch_related('variants').first()
        except Exception:
            pass

    # 4. ProductVariant lookup (api_product_id, pk, or sku)
    if not product:
        variant = None
        if clean_pk.isdigit():
            variant = ProductVariant.all_objects.filter(api_product_id=int(clean_pk), product__is_publicly_visible=True).select_related('product').first()
        if not variant:
            try:
                variant = ProductVariant.all_objects.filter(pk=clean_pk, product__is_publicly_visible=True).select_related('product').first()
            except Exception:
                pass
        if not variant:
            try:
                val_uuid = uuid.UUID(clean_pk)
                variant = ProductVariant.all_objects.filter(pk=val_uuid, product__is_publicly_visible=True).select_related('product').first()
            except Exception:
                pass
        if not variant:
            variant = ProductVariant.all_objects.filter(sku__iexact=clean_pk, product__is_publicly_visible=True).select_related('product').first()

        if variant and variant.product:
            product = variant.product

    # 5. Inactive or Hidden Product Fallback (Graceful display instead of 404)
    if not product:
        try:
            val_uuid = uuid.UUID(clean_pk)
            product = Product.all_objects.filter(pk=val_uuid).prefetch_related('variants').first()
        except Exception:
            try:
                product = Product.all_objects.filter(pk=clean_pk).prefetch_related('variants').first()
            except Exception:
                pass
        if product:
            is_inactive_product = True

    if not product or is_inactive_product:
        from apps.catalog.models import Category
        cat_filter = Product.objects.filter(is_active=True, is_publicly_visible=True, is_out_of_stock=False)
        suggested_products = cat_filter.select_related('category')[:8]
        categories = Category.objects.filter(is_active=True, is_publicly_visible=True, parent__isnull=True)[:10]
        return render(request, "site/product_unavailable.html", {
            "requested_id": clean_pk,
            "suggested_products": suggested_products,
            "categories": categories,
        }, status=200)

    if request.method == "POST":
        if is_inactive_product or not product.is_active or not product.is_publicly_visible or product.is_out_of_stock:
            if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                return JsonResponse({"success": False, "error": "⚠️ هذا المنتج غير متوفر للطلب حالياً."}, status=400)
            messages.error(request, "⚠️ هذا المنتج غير متوفر للطلب حالياً.")
            return redirect("catalog")
        if not request.user.is_authenticated: return redirect("site_login")

        # â”€â”€ Maintenance Mode Check â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        from apps.common.models import SiteMaintenanceMode
        _maint = SiteMaintenanceMode.get_settings()
        if not _maint.purchases_enabled:
            messages.error(request, f"⚠️ خدمة الشراء موقوفة مؤقتاً. {_maint.maintenance_message}")
            return redirect("catalog")

        variant_id = request.POST.get("variant_id")
        if not variant_id or variant_id == "default":
            variant = product.variants.filter(is_active=True).first() or product.variants.first()
            if not variant:
                p_price = getattr(product, 'price', None) or Decimal("0.00")
                variant = ProductVariant.objects.create(
                    product=product,
                    name=product.name,
                    sku=f"AUTO-{str(product.id)[:8]}",
                    price=p_price,
                    wholesale_price=p_price,
                    cost=product.cost_price or Decimal("0.00"),
                    is_active=True,
                    metadata={"qty_type": "fixed", "qty_min": 1, "qty_max": 1}
                )
        else:
            variant = get_object_or_404(ProductVariant, id=variant_id, product=product)

        if not variant.is_active or variant.is_temporarily_disabled:
            msg = "⚠️ هذه الباقة / الخدمة غير متوفرة حالياً لدى المزود."
            if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                return JsonResponse({"success": False, "error": msg}, status=400)
            messages.error(request, msg)
            return redirect("product_detail", pk=pk)

        from apps.orders.services import resolve_variant_provider_and_product, mark_variant_unavailable
        prov_prod, _ = resolve_variant_provider_and_product(variant)
        if prov_prod and (not prov_prod.is_active or not prov_prod.local_is_active):
            mark_variant_unavailable(variant, reason="Provider product is inactive", provider_product=prov_prod)
            msg = "⚠️ هذا المنتج غير متوفر حالياً في المخزون."
            if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                return JsonResponse({"success": False, "error": msg}, status=400)
            messages.error(request, msg)
            return redirect("product_detail", pk=pk)

        metadata = {}
        for key in request.POST:
            if key.startswith("custom_"):
                metadata[key.replace("custom_", "")] = request.POST.get(key)
        
        qty_val = request.POST.get("quantity", "1")
        try:
            quantity = int(qty_val)
            if quantity < 1:
                quantity = 1
        except ValueError:
            quantity = 1

        coupon_code = request.POST.get("coupon_code")
        from apps.site.context_processors import preferred_currency
        curr_ctx = preferred_currency(request)
        active_curr = curr_ctx.get("CURRENCY")
        currency_places = getattr(active_curr, "decimal_places", 2)
        if currency_places is None:
            currency_places = 2

        from decimal import Decimal, ROUND_HALF_UP
        base_unit_price = Decimal(str(variant.price)) if (variant.price and variant.price > Decimal("0.00")) else variant.get_price_for_user(request.user)

        client_disp = request.POST.get("displayed_price")
        displayed_unit_price = None
        if client_disp:
            try:
                c_val = Decimal(str(client_disp).strip())
                if c_val == base_unit_price.quantize(Decimal("1"), rounding=ROUND_HALF_UP) or                    c_val == base_unit_price.quantize(Decimal("0.01"), rounding=ROUND_HALF_UP) or                    (abs(c_val - base_unit_price) < Decimal("1.00") and c_val == round(base_unit_price)):
                    displayed_unit_price = c_val
            except (ValueError, TypeError):
                pass

        if displayed_unit_price is None:
            if currency_places == 0:
                displayed_unit_price = base_unit_price.quantize(Decimal("1"), rounding=ROUND_HALF_UP)
            elif currency_places == 2:
                displayed_unit_price = base_unit_price.quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)
            elif currency_places > 0:
                displayed_unit_price = base_unit_price.quantize(Decimal("10") ** -currency_places, rounding=ROUND_HALF_UP)
            else:
                displayed_unit_price = base_unit_price

        price = displayed_unit_price * Decimal(quantity)
        
        # Check Coupon for balance check
        discount_amount = Decimal("0.00")
        coupon = None
        if coupon_code:
            from apps.orders.services import validate_coupon
            coupon = Coupon.objects.filter(code__iexact=coupon_code).first()
            if coupon:
                try:
                    discount_amount = validate_coupon(coupon, request.user, variant, subtotal=price)
                    price -= discount_amount
                except ValueError as e:
                    messages.error(request, f"خطأ في الكوبون: {str(e)}")
                    coupon = None

        is_raqamiyat_product = False
        if not product.store:
            is_raqamiyat_product = True
        else:
            is_raqamiyat_product = bool(
                product.is_api_product or
                (product.api_provider and product.api_provider not in ("generic", "")) or
                product.variants.filter(cost__gt=Decimal("0")).exists() or
                Product.all_objects.filter(store__isnull=True, name=product.name).exists()
            )

        payment_method = request.POST.get("payment_method", "wallet")
        is_direct_gateway = (payment_method != "wallet")
        selected_gateway = None

        if is_direct_gateway:
            from apps.payments.models import PaymentGatewayIntegration, PaymentMethod
            from apps.common.tenant_utils import bypass_tenant_filter
            import uuid as _uuid

            def _is_valid_uuid(val):
                try:
                    _uuid.UUID(str(val))
                    return True
                except Exception:
                    return False

            current_store = getattr(request, "store", None)
            gw_store_filter = {"store": current_store} if current_store else {"store__isnull": True}
            with bypass_tenant_filter():
                if payment_method.startswith("gateway:"):
                    gw_val = payment_method.split(":", 1)[1]
                    if _is_valid_uuid(gw_val):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(pk=gw_val, is_active=True, **gw_store_filter).first()
                    if not selected_gateway:
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=gw_val, is_active=True, **gw_store_filter).first()
                elif payment_method.startswith("method:"):
                    pm_id = payment_method.split(":", 1)[1]
                    if _is_valid_uuid(pm_id):
                        pm = PaymentMethod.all_objects.filter(pk=pm_id, is_active=True, **gw_store_filter).first()
                        if pm and pm.gateway and pm.gateway.is_active:
                            selected_gateway = pm.gateway
                else:
                    selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=payment_method, is_active=True, **gw_store_filter).first()
                    if not selected_gateway and _is_valid_uuid(payment_method):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(pk=payment_method, is_active=True, **gw_store_filter).first()
                    if not selected_gateway and _is_valid_uuid(payment_method):
                        pm = PaymentMethod.all_objects.filter(pk=payment_method, is_active=True, **gw_store_filter).first()
                        if pm and pm.gateway and pm.gateway.is_active:
                            selected_gateway = pm.gateway

                if not selected_gateway:
                    if payment_method in ("paymera", "direct_paymera"):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.PAYMERA, is_active=True, **gw_store_filter).first()
                    elif payment_method in ("sham_cash", "shamcash", "direct_sham_cash"):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.SHAM_CASH, is_active=True, **gw_store_filter).first()
                    elif payment_method in ("mtn_pay", "mtn", "direct_mtn_pay"):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.MTN_PAY, is_active=True, **gw_store_filter).first()
                    elif payment_method in ("syriatel_cash", "syriatel", "direct_syriatel_cash"):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.SYRIATEL_CASH, is_active=True, **gw_store_filter).first()

            if not selected_gateway:
                err_msg = "بوابة الدفع الإلكتروني المحددة غير مفعلة حالياً."
                if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                    return JsonResponse({"success": False, "error": err_msg}, status=400)
                messages.error(request, err_msg)
                return redirect("product_detail", pk=pk)

            if selected_gateway.is_temporarily_unavailable:
                err_msg = selected_gateway.unavailable_message
                if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                    return JsonResponse({"success": False, "error": err_msg}, status=400)
                messages.error(request, err_msg)
                return redirect("product_detail", pk=pk)

        # Check balance only for wallet payments (including computed delivery shipping fee)
        shipping_name, shipping_phone, shipping_address, shipping_fee_usd, ship_meta = _resolve_web_shipping_and_save(request, request.POST)
        metadata.update(ship_meta)
        price_with_shipping = price + shipping_fee_usd

        if not is_direct_gateway:
            if request.user.wallet.available_balance < price_with_shipping:
                missing_amount = price_with_shipping - request.user.wallet.available_balance
                syp_curr_err = Currency.all_objects.filter(code__iexact="SYP", is_active=True).first()
                if syp_curr_err:
                    display_missing = syp_curr_err.from_base(missing_amount, "deposit")
                    currency_symbol = syp_curr_err.symbol or "ل.س"
                    missing_code = "SYP"
                else:
                    display_missing = missing_amount
                    currency_symbol = "ل.س"
                    missing_code = "SYP"
                err_msg = f"رصيدك في المتجر غير كافٍ. تحتاج إلى {float(display_missing):,.0f} {currency_symbol} إضافية لإتمام الطلب."
                if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                    return JsonResponse({"success": False, "error": err_msg}, status=400)
                messages.error(request, err_msg)
                request.session['missing_amount'] = str(display_missing)
                request.session['missing_currency'] = missing_code
                return redirect("product_detail", pk=pk)

        # Physical product shipping fallback defaults when optional/legacy caller omits fields
        schema_fields = []
        if isinstance(getattr(product, "form_schema", None), dict):
            schema_fields = product.form_schema.get("fields") or []
        if (product.product_type == "physical" or not getattr(product, "is_api_product", False)) and not schema_fields:
            if not shipping_name:
                shipping_name = getattr(request.user, "display_name", "") or getattr(request.user, "email", "") or "عميل رقميات"
            if not shipping_phone:
                shipping_phone = getattr(request.user, "phone_number", "") or getattr(request.user, "phone", "") or ""
            if not shipping_address:
                if ship_meta.get("shipping_lat") and ship_meta.get("shipping_lng"):
                    shipping_address = "سوريا — موقع محدد على الخريطة"
                else:
                    shipping_address = "سوريا — حسب التواصل"

        # Verification check (only for internal wallet debit)
        if not is_direct_gateway:
            if not v3_init_verification(request, request.user, "purchase"):
                request.session["v3_pending_purchase"] = {
                    "variant_id": str(variant.id),
                    "coupon_code": coupon_code,
                    "metadata": metadata,
                    "shipping_name": shipping_name,
                    "shipping_phone": shipping_phone,
                    "shipping_address": shipping_address,
                    "quantity": quantity,
                    "payment_method": payment_method,
                }
                last_verified = request.session.get("v3_action_verified_at")
                if not last_verified or (timezone.now() - timezone.datetime.fromisoformat(last_verified)).total_seconds() > 300:
                    methods = request.session.get("v3_auth_methods", [])
                    return redirect("site_2fa_verify" if (methods and methods[0] == "APP") else "site_verify_otp")

        # Duplicate submission protection (3-second window)
        import time as _time
        attempt_sig = f"{variant.id}:{quantity}:{payment_method}:{price}"
        last_attempt = request.session.get("last_order_attempt")
        now_ts = _time.time()
        if isinstance(last_attempt, dict) and last_attempt.get("sig") == attempt_sig and (now_ts - float(last_attempt.get("ts", 0))) < 3.0:
            dup_msg = "تم إرسال طلبك بالفعل، يرجى الانتظار قليلاً لعدم تكرار الطلب."
            if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                return JsonResponse({"success": False, "error": dup_msg}, status=429)
            messages.warning(request, dup_msg)
            return redirect("dashboard_orders")
        request.session["last_order_attempt"] = {"sig": attempt_sig, "ts": now_ts}

        # Purchase Logic: Direct Gateway vs Wallet
        if is_direct_gateway:
            from apps.orders.services import create_pending_gateway_order
            from apps.payments.gateways import gateway_for, PaymentGatewayError
            try:
                gateway_curr = (request.POST.get("gateway_currency") or request.POST.get("shamcash_currency") or "USD").strip().upper()
                if gateway_curr not in ("USD", "SYP"):
                    gateway_curr = "USD"
                order_metadata = dict(metadata or {})
                order_metadata["gateway_currency"] = gateway_curr
                order_metadata["selected_currency"] = gateway_curr
                order_metadata["currency_places"] = 2
                order_metadata["displayed_unit_price"] = str(base_unit_price)

                order = create_pending_gateway_order(
                    customer=request.user,
                    variant_id=variant.id,
                    quantity=quantity,
                    fulfillment_data={},
                    coupon=coupon,
                    metadata=order_metadata,
                    shipping_name=shipping_name,
                    shipping_phone=shipping_phone,
                    shipping_address=shipping_address,
                    shipping_fee=shipping_fee_usd,
                    gateway_code=selected_gateway.provider,
                    exact_unit_price=base_unit_price,
                )
                gw_instance = gateway_for(selected_gateway)
                gw_res = gw_instance.create_order_payment(order, request=request)
                payment_url = gw_res.get("url")
                if not payment_url:
                    raise PaymentGatewayError("لم يتم استلام رابط الدفع من بوابة الدفع.")
                if gw_instance.code == "sham_cash":
                    from apps.payments.views_shamcash import resolve_shamcash_client_redirect_url
                    payment_url = resolve_shamcash_client_redirect_url(request, payment_url)

                if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                    return JsonResponse({
                        "success": True,
                        "redirect_url": payment_url,
                        "order_id": str(order.id),
                    })
                return redirect(payment_url)
            except Exception as e:
                if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                    return JsonResponse({"success": False, "error": str(e)}, status=400)
                messages.error(request, str(e))
                return redirect("product_detail", pk=pk)
        else:
            from apps.orders.services import create_order
            try:
                order = create_order(
                    customer=request.user,
                    variant_id=variant.id,
                    quantity=quantity,
                    coupon=coupon,
                    metadata=metadata,
                    shipping_name=shipping_name,
                    shipping_phone=shipping_phone,
                    shipping_address=shipping_address,
                    shipping_fee=shipping_fee_usd,
                )
                if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                    from apps.site.templatetags.site_tags import clean_fulfillment_items
                    fulfillment = dict(clean_fulfillment_items(order.fulfillment_data))
                    return JsonResponse({
                        "success": True,
                        "order_id": str(order.id),
                        "order_number": str(order.number),
                        "order_status": order.status,
                        "status_display": order.get_status_display(),
                        "api_order_id": order.api_order_id or "",
                        "fulfillment": fulfillment,
                        "server_responses": order.get_server_responses(),
                        "order_url": reverse('dashboard_order_detail', kwargs={'pk': order.id})
                    })
                return redirect(f"{reverse('dashboard_order_detail', kwargs={'pk': order.id})}?new=1")
            except Exception as e:
                if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                    return JsonResponse({"success": False, "error": str(e)}, status=400)
                messages.error(request, str(e))
                return redirect("product_detail", pk=pk)

    # 1. Real-time availability check for provider-linked variants:
    try:
        from apps.providers.models import ProviderMapping
        # Deactivate mapped variants whose provider product is inactive
        inactive_mapped_var_ids = list(
            ProviderMapping.objects.filter(
                local_variant__product=product
            ).filter(
                Q(provider_product__is_active=False) | Q(provider_product__local_is_active=False)
            ).values_list("local_variant_id", flat=True)
        )
        if inactive_mapped_var_ids:
            ProductVariant.all_objects.filter(id__in=inactive_mapped_var_ids).update(is_active=False, is_temporarily_disabled=True)

        # Restore mapped variants whose provider product is active
        active_mapped_var_ids = list(
            ProviderMapping.objects.filter(
                local_variant__product=product,
                provider_product__is_active=True,
                provider_product__local_is_active=True
            ).values_list("local_variant_id", flat=True)
        )
        if active_mapped_var_ids:
            ProductVariant.all_objects.filter(id__in=active_mapped_var_ids).update(is_active=True, is_temporarily_disabled=False)
    except Exception:
        pass

    all_vars_qs = product.variants.all().exclude(name__icontains='(#').exclude(name__icontains='null').order_by('sort_order', 'price')
    variants = list(all_vars_qs)
    active_variants = [v for v in variants if v.is_active and not v.is_temporarily_disabled]

    if not active_variants:
        if not product.is_out_of_stock:
            product.is_out_of_stock = True
            product.save(update_fields=["is_out_of_stock"])
        is_inactive_product = True
        active_variant = variants[0] if variants else None
    else:
        if product.is_out_of_stock:
            product.is_out_of_stock = False
            product.save(update_fields=["is_out_of_stock"])
        is_inactive_product = False
        active_variant = active_variants[0]
    related_products = list(Product.objects.filter(category=product.category, is_active=True, is_publicly_visible=True).exclude(pk=product.pk).select_related("category").prefetch_related("variants")[:4])
    gallery_images = list(product.gallery.all())
    
    missing_amount = request.session.pop('missing_amount', None)
    missing_currency = request.session.pop('missing_currency', None)

    # Prepare available payment gateways for direct checkout
    is_raqamiyat_product = False
    if not product.store:
        is_raqamiyat_product = True
    else:
        is_raqamiyat_product = bool(
            product.is_api_product or
            (product.api_provider and product.api_provider not in ("generic", "")) or
            product.variants.filter(cost__gt=Decimal("0")).exists() or
            Product.all_objects.filter(store__isnull=True, name=product.name).exists()
        )

    gateway_methods = []
    from apps.payments.models import PaymentGatewayIntegration, PaymentMethod
    from apps.common.tenant_utils import bypass_tenant_filter
    seen_gw_ids = set()
    seen_providers = set()

    with bypass_tenant_filter():
        target_store = product.store or getattr(request, "store", None)
        if target_store:
            gateways_to_evaluate = list(PaymentGatewayIntegration.all_objects.filter(store=target_store, is_active=True))
        else:
            gateways_to_evaluate = list(PaymentGatewayIntegration.all_objects.filter(store__isnull=True, is_active=True))

        for gw in gateways_to_evaluate:
            if gw.id in seen_gw_ids or gw.provider in seen_providers:
                continue
            seen_gw_ids.add(gw.id)
            seen_providers.add(gw.provider)

            # Look up associated PaymentMethod in the site to read user configured name and logo
            pm = PaymentMethod.all_objects.filter(gateway=gw, is_active=True).first()

            # Dynamic name: prioritize clean provider title or user configured name
            if gw.provider == "sham_cash":
                default_gw_name = "شام كاش"
            elif gw.provider == "paymera":
                default_gw_name = "بيميرا"
            elif gw.provider == "mtn_pay":
                default_gw_name = "Cash Mobile"
            elif gw.provider == "syriatel_cash":
                default_gw_name = "سيريتل كاش"
            else:
                default_gw_name = gw.get_provider_display() or gw.name
            gw_name = (gw.name if gw.name and not any(ch in gw.name for ch in ['\ufffd', '?']) else "") or (pm.name if pm and pm.name and not any(ch in pm.name for ch in ['\ufffd', '?']) else "") or default_gw_name
            if gw.provider == "mtn_pay" and ("MTNPay" in gw_name or "إم تي إن" in gw_name):
                gw_name = "Cash Mobile"

            # Dynamic logo: prioritize Gateway & PaymentMethod logo from DB
            gw_logo = ""
            if gw.logo:
                try:
                    if gw.logo.name and "shamcash.svg" not in gw.logo.name:
                        gw_logo = gw.logo.url
                except Exception:
                    pass
            if not gw_logo and pm and pm.logo:
                try:
                    if pm.logo.name and "shamcash.svg" not in pm.logo.name:
                        gw_logo = pm.logo.url
                except Exception:
                    pass
            if not gw_logo and getattr(gw, "logo_url", None):
                gw_logo = gw.logo_url
            if not gw_logo and pm and getattr(pm, "logo_url", None):
                gw_logo = pm.logo_url

            gateway_methods.append({
                "id": f"gateway:{gw.id}",
                "code": gw.provider,
                "name": gw_name,
                "provider_name": gw.get_provider_display(),
                "logo": gw_logo,
                "is_coming_soon": bool(gw.is_coming_soon),
                "is_maintenance_mode": bool(gw.is_maintenance_mode),
                "is_unavailable": gw.is_temporarily_unavailable,
                "unavailable_label": gw.unavailable_badge_label,
                "fee_percent": float(getattr(gw, "deposit_fee_percent", 0) or 0),
            })

    # Navigation: previous and next products across products in current category (or store catalog fallback)
    if product.category:
        category_qs = Product.objects.filter(category=product.category, is_active=True)
    else:
        category_qs = Product.objects.filter(is_active=True)

    if product.store:
        category_qs = category_qs.filter(store=product.store)
    else:
        category_qs = category_qs.filter(store__isnull=True)

    cat_product_ids = list(category_qs.order_by('sort_order', 'created_at', 'id').values_list('id', flat=True))
    total_category_products = len(cat_product_ids)
    
    prev_product = None
    next_product = None
    product_index = 1
    
    if total_category_products > 0:
        try:
            cur_idx = cat_product_ids.index(product.id)
            product_index = cur_idx + 1
            if total_category_products > 1:
                prev_id = cat_product_ids[(cur_idx - 1) % total_category_products]
                next_id = cat_product_ids[(cur_idx + 1) % total_category_products]
                prev_product = Product.objects.filter(id=prev_id).only('id', 'name', 'category', 'image').first()
                next_product = Product.objects.filter(id=next_id).only('id', 'name', 'category', 'image').first()
        except (ValueError, IndexError):
            product_index = 1
    else:
        total_category_products = 1

    # Determine if this product is an instant delivery product (numbers, accounts, keys, vouchers, software)
    is_instant_product = False
    if product.product_type != "physical":
        prod_name_lower = product.name.lower()
        cat_name_lower = (product.category.name.lower() if product.category else "")
        instant_keywords = ["whatsapp", "واتساب", "رقم", "أرقام", "ارقام", "تفعيل", "كود", "أكواد", "اكواد", "قسيمة", "بطاقة", "كرت", "سيريال", "مفتاح", "key", "license", "gift", "voucher", "card", "vpn", "telegram", "تيليجرام", "حساب", "اشتراك"]
        if any(k in prod_name_lower or k in cat_name_lower for k in instant_keywords):
            is_instant_product = True
        elif any(getattr(v, 'delivery_type', '') == "keys" for v in variants):
            is_instant_product = True

    # Build variants_with_prices for accurate multi-currency and ShamCash conversions
    variants_with_prices = []
    from apps.site.context_processors import preferred_currency
    curr_ctx = preferred_currency(request)
    pref_curr = curr_ctx.get("CURRENCY")
    
    for v in variants:
        v_base = v.get_price_for_user(request.user) if (request.user.is_authenticated) else v.price
        if not v_base or v_base <= Decimal("0.00"):
            v_base = Decimal(str(v.price or "0.00"))
        
        if pref_curr and pref_curr.code != "USD":
            v_conv = pref_curr.from_base(v_base, operation="deposit")
        else:
            v_conv = v_base
        
        c_places = getattr(pref_curr, "decimal_places", 2)
        if c_places == 0:
            formatted_p = f"{Decimal(str(v_conv)):,.0f}"
            raw_p = float(Decimal(str(v_conv)).quantize(Decimal("1")))
        else:
            formatted_p = f"{Decimal(str(v_conv)):,.2f}"
            raw_p = float(Decimal(str(v_conv)).quantize(Decimal("0.01")))
            
        variants_with_prices.append({
            "variant": v,
            "base_price": float(Decimal(str(v_base)).quantize(Decimal("0.01"))),
            "converted_price": formatted_p,
            "raw_converted_price": raw_p,
            "is_temporarily_disabled": v.is_temporarily_disabled or not v.is_active,
        })

    from apps.catalog.models import ProductReview
    from django.db.models import Avg
    approved_reviews = list(
        ProductReview.objects.filter(product=product, status=ProductReview.Status.APPROVED)
        .select_related("user")
        .order_by("-created_at")[:30]
    )
    reviews_count = len(approved_reviews)
    avg_rating = round(sum(r.rating for r in approved_reviews) / reviews_count, 1) if reviews_count else 0.0
    user_review = (
        ProductReview.objects.filter(product=product, user=request.user).first()
        if request.user.is_authenticated
        else None
    )
    can_review = bool(_user_eligible_product_order(request.user, product)) if request.user.is_authenticated else False

    import json as _json
    from apps.accounts.models import KYCSettings
    from apps.orders.syria_shipping import build_governorates_payload
    _syp_curr = Currency.all_objects.filter(code="SYP", is_active=True).first()
    _syp_rate_val = float(_syp_curr.buy_rate) if (_syp_curr and _syp_curr.buy_rate) else 15000.0
    try:
        _ship_overrides = KYCSettings.get_settings().governorate_shipping_fees
    except Exception:
        _ship_overrides = {}
    _govs_json = _json.dumps(build_governorates_payload(_ship_overrides, syp_rate=_syp_rate_val), ensure_ascii=False)
    _prefs_json = _json.dumps(_get_checkout_prefs(request), ensure_ascii=False)

    return render(request, "site/product_detail.html", {
        "product": product, 
        "variants": variants,
        "variants_with_prices": variants_with_prices,
        "active_variant": active_variant,
        "related_products": related_products,
        "gallery_images": gallery_images,
        "missing_amount": missing_amount,
        "missing_currency": missing_currency,
        "gateway_methods": gateway_methods,
        "syp_rate": _syp_rate_val,
        "shipping_governorates_json": _govs_json,
        "saved_checkout_prefs_json": _prefs_json,
        "prev_product": prev_product,
        "next_product": next_product,
        "product_index": product_index,
        "total_category_products": total_category_products,
        "is_instant_product": is_instant_product,
        "is_inactive_product": is_inactive_product or not product.is_active or product.is_out_of_stock,
        "approved_reviews": approved_reviews,
        "reviews_count": reviews_count,
        "avg_rating": avg_rating,
        "user_review": user_review,
        "can_review": can_review,
    })


def ajax_validate_coupon(request):
    try:
        from apps.orders.services import calculate_variant_subtotal, validate_coupon
        variant_id = request.GET.get("variant_id")
        code = request.GET.get("code", "").strip()
        qty_val = request.GET.get("quantity", "1")
        
        if not variant_id or not code:
            return JsonResponse({"valid": False, "error": "بيانات ناقصة"})
            
        try:
            quantity = int(qty_val)
            if quantity < 1:
                quantity = 1
        except ValueError:
            quantity = 1
            
        variant = ProductVariant.objects.select_related("product").get(id=variant_id)
        coupon = Coupon.objects.filter(code__iexact=code).first()
        
        if not coupon:
            return JsonResponse({"valid": False, "error": "الكوبون غير صحيح"})
            
        price = calculate_variant_subtotal(variant, request.user, quantity)
        try:
            discount = validate_coupon(coupon, request.user, variant, subtotal=price)
            new_total = price - discount
            return JsonResponse({
                "valid": True,
                "discount_amount": float(discount),
                "new_total": float(new_total),
                "message": f"تم تطبيق الكوبون بنجاح: خصم بقيمة {discount} USD"
            })
        except ValueError as e:
            return JsonResponse({"valid": False, "error": str(e)})

    except Exception as e:
        return JsonResponse({"valid": False, "error": "حدث خطأ أثناء التحقق من الكوبون"})

# ==========================================
# --- ADMINISTRATIVE VIEWS (V4) ---
# ==========================================

@staff_required
def control_dashboard(request):
    from apps.payments.models import DepositRequest, WithdrawalRequest
    from apps.stores.models import Store
    store = getattr(request, "store", None)
    
    # On the main platform, support filtering by sub-store
    store_filter_id = request.GET.get("store_id", "").strip() if not store else None
    selected_store = None
    all_stores_list = []

    if store:
        # We're inside a sub-store context
        users_qs = User.objects.filter(store=store)
        deposits_qs = DepositRequest.objects.filter(is_verified=True, status=DepositRequest.Status.PENDING)
        orders_qs = Order.objects.all()
    else:
        # Main platform — show cross-store data
        all_stores_list = Store.objects.order_by("name")
        if store_filter_id == "main":
            users_qs = User.all_objects.filter(store__isnull=True)
            deposits_qs = DepositRequest.all_objects.filter(is_verified=True, status=DepositRequest.Status.PENDING, store__isnull=True)
            orders_qs = Order.all_objects.filter(store__isnull=True)
        elif store_filter_id:
            try:
                selected_store = Store.objects.get(pk=store_filter_id)
                users_qs = User.all_objects.filter(store=selected_store)
                deposits_qs = DepositRequest.all_objects.filter(is_verified=True, status=DepositRequest.Status.PENDING, store=selected_store)
                orders_qs = Order.all_objects.filter(store=selected_store)
            except Store.DoesNotExist:
                users_qs = User.all_objects.none()
                deposits_qs = DepositRequest.all_objects.none()
                orders_qs = Order.all_objects.none()
        else:
            # Default: show ALL across all stores
            users_qs = User.all_objects.all()
            deposits_qs = DepositRequest.all_objects.filter(is_verified=True, status=DepositRequest.Status.PENDING)
            orders_qs = Order.all_objects.all()

    stats = {
        "users": users_qs.count(),
        "pending_deposits": deposits_qs.count(),
        "pending_withdrawals": WithdrawalRequest.objects.filter(status=WithdrawalRequest.Status.PENDING, is_verified=True).count(),
        "open_tickets": ChatRoom.objects.exclude(status=ChatRoom.Status.CLOSED).count()
    }
    categories_summary = Category.objects.filter(is_active=True).annotate(product_count=Count('products')).order_by('sort_order')[:5]

    return render(request, "site/control_dashboard.html", {
        "stats": stats,
        "categories_summary": categories_summary,
        "recent_orders": orders_qs.select_related('customer').order_by('-created_at')[:5],
        "recent_deposits": deposits_qs.select_related('user', 'payment_method').order_by('-created_at')[:5],
        "recent_users": users_qs.order_by('-date_joined')[:5],
        "all_stores_list": all_stores_list,
        "selected_store_id": store_filter_id or "",
        "selected_store": selected_store,
    })

@finance_required
def control_deposits(request):
    base_qs = DepositRequest.objects.filter(
        Q(is_verified=True) | Q(status=DepositRequest.Status.COMPLETED) | Q(metadata__refund_status="pending")
    ).select_related('user', 'payment_method', 'currency').order_by('-created_at')

    pending_refunds_count = base_qs.filter(metadata__refund_status="pending").count()
    deposits = base_qs

    q = request.GET.get("q")
    if q:
        q = q.strip()
        deposits = deposits.filter(
            Q(transaction_id__icontains=q) |
            Q(user__email__icontains=q) |
            Q(user__first_name__icontains=q) |
            Q(user__last_name__icontains=q)
        )

    current_status = request.GET.get("status")
    if current_status:
        current_status = current_status.strip()
        if current_status == "refund_pending":
            deposits = deposits.filter(metadata__refund_status="pending")
        elif current_status == "refunded":
            deposits = deposits.filter(Q(metadata__refunded=True) | Q(metadata__refund_status="approved"))
        else:
            deposits = deposits.filter(status=current_status)

    latest_deposit = deposits.first()

    return render(request, "site/control_deposits.html", {
        "deposits": deposits,
        "latest_deposit": latest_deposit,
        "status_choices": DepositRequest.Status.choices,
        "current_status": current_status,
        "pending_refunds_count": pending_refunds_count,
        "query": q
    })

@finance_required
def control_withdrawals(request):
    import uuid
    withdrawals = WithdrawalRequest.objects.filter(is_verified=True).select_related('user', 'payment_method', 'currency').order_by('-created_at')
    
    q = request.GET.get("q")
    if q:
        q = q.strip()
        is_uuid = False
        try:
            uuid.UUID(q)
            is_uuid = True
        except ValueError:
            pass
            
        if is_uuid:
            withdrawals = withdrawals.filter(id=q)
        else:
            withdrawals = withdrawals.filter(
                Q(user__email__icontains=q) |
                Q(user__first_name__icontains=q) |
                Q(user__last_name__icontains=q)
            )
            
    current_status = request.GET.get("status")
    if current_status:
        current_status = current_status.strip()
        withdrawals = withdrawals.filter(status=current_status)
        
    return render(request, "site/control_withdrawals.html", {
        "withdrawals": withdrawals,
        "status_choices": WithdrawalRequest.Status.choices,
        "current_status": current_status,
        "query": q
    })

@admin_required
def control_transfers(request):
    from apps.wallets.models import BalanceTransfer
    qs = BalanceTransfer.objects.all().select_related("sender", "recipient", "currency").order_by("-created_at")
    if request.store:
        qs = qs.filter(sender__store=request.store)
    
    q = request.GET.get("q")
    if q:
        qs = qs.filter(
            Q(reference__icontains=q) | 
            Q(sender__email__icontains=q) | 
            Q(recipient__email__icontains=q) |
            Q(sender__uid__iexact=q) |
            Q(recipient__uid__iexact=q)
        )
        
    return render(request, "site/control_transfers.html", {
        "page_obj": Paginator(qs, 50).get_page(request.GET.get("page")),
        "query": q
    })

@admin_required
def control_transfer_reverse(request, pk):
    from apps.wallets.models import BalanceTransfer
    from apps.wallets.services import reverse_p2p_transfer, WalletError
    
    if request.method == "POST":
        if request.store:
            transfer = get_object_or_404(BalanceTransfer, pk=pk, sender__store=request.store)
        else:
            transfer = get_object_or_404(BalanceTransfer, pk=pk)
        try:
            reverse_p2p_transfer(transfer, admin_user=request.user)
            messages.success(request, f"تم إلغاء واسترداد التحويل ({transfer.reference}) بنجاح.")
        except WalletError as e:
            messages.error(request, str(e))
        except Exception as e:
            messages.error(request, f"حدث خطأ أثناء الإلغاء: {str(e)}")
            
    return redirect("control_transfers")

@admin_required
def control_transfer_suspend(request, pk):
    from apps.wallets.models import BalanceTransfer
    from apps.wallets.services import suspend_p2p_transfer, WalletError
    
    if request.method == "POST":
        if request.store:
            transfer = get_object_or_404(BalanceTransfer, pk=pk, sender__store=request.store)
        else:
            transfer = get_object_or_404(BalanceTransfer, pk=pk)
        try:
            suspend_p2p_transfer(transfer, admin_user=request.user)
            messages.success(request, f"تم تعليق الحوالة ({transfer.reference}) بنجاح وحجز الرصيد من المستلم.")
        except WalletError as e:
            messages.error(request, str(e))
        except Exception as e:
            messages.error(request, f"حدث خطأ أثناء تعليق الحوالة: {str(e)}")
            
    return redirect("control_transfers")

@admin_required
def control_transfer_unsuspend(request, pk):
    from apps.wallets.models import BalanceTransfer
    from apps.wallets.services import unsuspend_p2p_transfer, WalletError
    
    if request.method == "POST":
        if request.store:
            transfer = get_object_or_404(BalanceTransfer, pk=pk, sender__store=request.store)
        else:
            transfer = get_object_or_404(BalanceTransfer, pk=pk)
        try:
            unsuspend_p2p_transfer(transfer, admin_user=request.user)
            messages.success(request, f"تم إلغاء تعليق الحوالة ({transfer.reference}) بنجاح وإرجاع الرصيد للمستلم.")
        except WalletError as e:
            messages.error(request, str(e))
        except Exception as e:
            messages.error(request, f"حدث خطأ أثناء إلغاء التعليق: {str(e)}")
            
    return redirect("control_transfers")

@admin_required
def control_transfer_edit_amount(request, pk):
    from apps.wallets.models import BalanceTransfer
    from apps.wallets.services import edit_p2p_transfer_amount, WalletError
    
    if request.method == "POST":
        if request.store:
            transfer = get_object_or_404(BalanceTransfer, pk=pk, sender__store=request.store)
        else:
            transfer = get_object_or_404(BalanceTransfer, pk=pk)
        new_amount_str = request.POST.get("new_amount")
        try:
            new_amount = Decimal(new_amount_str)
            edit_p2p_transfer_amount(transfer, new_amount, admin_user=request.user)
            messages.success(request, f"تم تعديل مبلغ الحوالة ({transfer.reference}) إلى {new_amount} {transfer.currency.code} بنجاح.")
        except Exception as e:
            if isinstance(e, WalletError):
                messages.error(request, str(e))
            else:
                messages.error(request, "يرجى إدخال مبلغ صحيح.")
            
    return redirect("control_transfers")

# ==========================================
# --- FINANCIAL NOTIFICATION HELPERS ---
# ==========================================

from urllib.parse import urljoin

def send_financial_notification(user, title, body, action_url="/dashboard/wallet/"):
    # Rely entirely on notify_user which now natively handles in-app, push, and email based on user preferences.
    try:
        notify_user(user=user, title=title, body=body, action_url=action_url, category='financial', priority="high")
    except Exception as e:
        pass

    # Check Email Preferences
    from apps.notifications.models import NotificationSetting
    settings_obj, _ = NotificationSetting.objects.get_or_create(user=user)
    if not settings_obj.email_financial:
        return

    # 2. Email Notification with Modern Design
    subject = f"{title} | Raqamiyat"
    # Ensure no double slashes in URL
    full_url = urljoin(settings.SITE_URL, action_url)

    html_content = f"""
    <!DOCTYPE html>
    <html dir="rtl" lang="ar">
    <head>
        <meta charset="UTF-8">
        <style>
            .container {{
                font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
                max-width: 600px;
                margin: 0 auto;
                padding: 40px 20px;
                background-color: #f8fafc;
            }}
            .card {{
                background-color: #ffffff;
                border-radius: 24px;
                overflow: hidden;
                box-shadow: 0 10px 25px rgba(0,0,0,0.05);
                border: 1px solid #e2e8f0;
            }}
            .header {{
                background: linear-gradient(135deg, #0891b2 0%, #06b6d4 100%);
                padding: 40px 20px;
                text-align: center;
                color: #ffffff;
            }}
            .logo {{
                font-size: 28px;
                font-weight: 900;
                letter-spacing: 1px;
                margin: 0;
                text-shadow: 0 2px 4px rgba(0,0,0,0.1);
            }}
            .content {{
                padding: 40px;
            }}
            .title {{
                color: #0f172a;
                font-size: 22px;
                font-weight: 800;
                margin-top: 0;
                margin-bottom: 20px;
                text-align: center;
            }}
            .message {{
                font-size: 16px;
                line-height: 1.8;
                color: #334155;
                margin-bottom: 30px;
                text-align: right;
            }}
            .cta-container {{
                text-align: center;
                margin-bottom: 20px;
            }}
            .cta-button {{
                display: inline-block;
                padding: 14px 32px;
                background-color: #0891b2;
                color: #ffffff !important;
                text-decoration: none;
                border-radius: 12px;
                font-weight: 700;
                font-size: 16px;
                transition: background-color 0.2s;
            }}
            .security-notice {{
                margin-top: 40px;
                padding: 20px;
                background-color: #fff1f2;
                border-radius: 16px;
                border: 1px solid #fecdd3;
            }}
            .security-title {{
                margin: 0 0 8px 0;
                font-size: 14px;
                color: #be123c;
                font-weight: 800;
                display: flex;
                align-items: center;
            }}
            .security-text {{
                margin: 0;
                font-size: 13px;
                color: #e11d48;
                line-height: 1.6;
            }}
            .footer {{
                margin-top: 30px;
                text-align: center;
                color: #94a3b8;
                font-size: 12px;
            }}
        </style>
    </head>
    <body>
        <div class="container">
            <div class="card">
                <div class="header">
                    <h1 class="logo">رقميات | RAQAMIYAT</h1>
                </div>
                <div class="content">
                    <h2 class="title">{title}</h2>
                    <div class="message">{body}</div>

                    <div class="cta-container">
                        <a href="{full_url}" class="cta-button">عرض في المنصة</a>
                    </div>

                    <div class="security-notice">
                        <p class="security-title">⚠️ تنبيه أمني:</p>
                        <p class="security-text">
                            إذا لم تكن قد قمت بهذه العملية بنفسك، يرجى تغيير كلمة مرور حسابك فوراً والتواصل مع فريق الدعم الفني لحماية حسابك.
                        </p>
                    </div>
                </div>
            </div>
            <div class="footer">
                <p>© 2026 مؤسسة رامي قصاص بن ماهر لخدمات الوساطة الرقمية. جميع الحقوق محفوظة.</p>
                <p>تم إرسال هذا البريد تلقائياً، يرجى عدم الرد عليه.</p>
            </div>
        </div>
    </body>
    </html>
    """
    try:
        from apps.accounts.services import send_brevo_email
        send_brevo_email(to_email=user.email, to_name=user.get_full_name() or user.email, subject=subject, html_content=html_content)
    except: pass

@finance_required
def control_deposit_detail(request, pk):
    from apps.payments.models import DepositRequest
    qs = DepositRequest.objects.select_related('user', 'currency', 'payment_method')
    if getattr(request, "store", None) and not request.user.is_superuser:
        qs = qs.filter(store=request.store)
    deposit = get_object_or_404(qs, pk=pk)

    if request.method == "POST":
        action = request.POST.get("action")
        admin_note = request.POST.get("admin_note", "")

        try:
            with transaction.atomic():
                if action == "approve":
                    if deposit.status == DepositRequest.Status.COMPLETED:
                        raise ValueError("تم اعتماد هذا الطلب مسبقاً.")

                    original_requested_amount = deposit.amount
                    override_amount = request.POST.get("amount")
                    if override_amount:
                        # Admin is specifying the FINAL amount to credit
                        final_amount = Decimal(str(override_amount))
                        deposit.final_amount = final_amount
                        deposit.amount = final_amount # Treat as gross if they want it exact
                        deposit.fee_amount = Decimal("0.00")
                        deposit._fees_calculated = True
                    else:
                        final_amount = deposit.final_amount

                    wallet = get_or_create_wallet(deposit.user)
                    if deposit.currency.code == wallet.currency.code:
                        wallet_final_amount = final_amount
                    else:
                        base_val = deposit.currency.to_base(final_amount, "deposit")
                        wallet_final_amount = wallet.currency.from_base(base_val, "deposit")

                    if wallet_final_amount <= 0:
                        raise ValueError("يجب أن يكون المبلغ أكبر من صفر.")

                    use_pending = bool(deposit.wallet_amount and deposit.wallet_amount > Decimal("0.00") and wallet.pending_balance >= deposit.wallet_amount)
                    credit_wallet(
                        wallet_id=wallet.id,
                        amount=wallet_final_amount,
                        reference=f"deposit:{deposit.id}",
                        description=f"إيداع عبر {deposit.payment_method.name}",
                        created_by=request.user,
                        source="deposit",
                        metadata={
                            "from_pending": use_pending,
                            "pending_amount": str(deposit.wallet_amount),
                            "source_amount": str(deposit.amount),
                            "source_currency": deposit.currency.code,
                            "final_amount": str(final_amount),
                            "transaction_id": deposit.transaction_id
                        }
                    )

                    # Ensure record reflects what was actually credited
                    deposit.wallet_amount = wallet_final_amount
                    deposit.status = DepositRequest.Status.COMPLETED
                    deposit.reviewed_by = request.user
                    deposit.reviewed_at = timezone.now()
                    if admin_note:
                        deposit.admin_note = admin_note
                    deposit.save()

                    # Update Global Payment Method Cap (Task 5) - Still needed as it's a lifetime cap
                    try:
                        amount_in_usd = deposit.currency.to_base(deposit.final_amount, "deposit")
                        method = deposit.payment_method
                        method.global_deposit_usage += amount_in_usd
                        if method.global_deposit_cap > 0 and method.global_deposit_usage >= method.global_deposit_cap:
                            method.is_maintenance_mode = True
                            # Notify Admin
                            from apps.notifications.services import notify_staff
                            notify_staff(
                                title="تجاوز الحد الأقصى لطريقة الدفع",
                                body=f"وصلت طريقة الدفع {method.name} للحد الأقصى المسموح به ({method.global_deposit_cap:,.2f} USD). تم تحويلها لوضع الصيانة تلقائياً.",
                                category="system"
                            )
                        method.save()
                    except: pass
                    # Transparent body showing original vs approved if changed
                    amount_text = f"{deposit.final_amount:,.2f} {deposit.currency.code}"
                    if override_amount and Decimal(str(override_amount)) != original_requested_amount:
                        body_msg = f"تمت مراجعة طلب الإيداع رقم {deposit.id}. تم اعتماد مبلغ {amount_text} بدلاً من المبلغ المطلوب {original_requested_amount:,.2f} {deposit.currency.code}. تم إضافة {deposit.wallet_amount:,.2f} {wallet.currency.code} إلى رصيد محفظتك."
                    else:
                        body_msg = f"تم قبول طلب الإيداع رقم {deposit.id} بنجاح. المبلغ المعتمد: {amount_text}. تم إضافة {deposit.wallet_amount:,.2f} {wallet.currency.code} إلى رصيد محفظتك."

                    send_financial_notification(
                        user=deposit.user,
                        title="تم قبول طلب الإيداع",
                        body=body_msg
                    )
                    messages.success(request, "تم قبول طلب الإيداع بنجاح.")

                elif action == "reject":
                    if deposit.status == DepositRequest.Status.COMPLETED:
                        raise ValueError("لا يمكن رفض طلب مكتمل.")
                    
                    if deposit.status != DepositRequest.Status.REJECTED:
                        wallet = get_object_or_404(Wallet, user=deposit.user)
                        if deposit.wallet_amount and deposit.wallet_amount > Decimal("0.00") and wallet.pending_balance >= deposit.wallet_amount:
                            from apps.wallets.services import cancel_pending_deposit
                            try:
                                cancel_pending_deposit(
                                    wallet_id=wallet.id,
                                    amount=deposit.wallet_amount,
                                    reference=f"deposit_reject:{deposit.id}",
                                    description=f"إلغاء إيداع معلق مرفوض عبر {deposit.payment_method.name}",
                                    created_by=request.user
                                )
                            except Exception:
                                pass
                        # Task 2 & 3: Reverse Usage
                        try:
                            amt_usd = deposit.currency.to_base(deposit.amount, "deposit")
                            deposit.user.add_deposit_usage(-amt_usd)
                            deposit.payment_method.add_deposit_usage(-amt_usd)
                        except: pass

                    deposit.status = DepositRequest.Status.REJECTED
                    deposit.admin_note = admin_note
                    deposit.reviewed_by = request.user
                    deposit.reviewed_at = timezone.now()
                    deposit.save()
                    
                    send_financial_notification(
                        user=deposit.user,
                        title="تم رفض طلب الإيداع",
                        body=f"نعتذر، تم رفض طلب الإيداع رقم {deposit.id}. السبب: {admin_note}"
                    )
                    messages.warning(request, "تم رفض طلب الإيداع.")

                elif action == "correct":
                    if deposit.status != DepositRequest.Status.COMPLETED:
                        raise ValueError("يمكن تصحيح الطلبات المكتملة فقط.")

                    new_amount_str = request.POST.get("new_amount")
                    if not new_amount_str:
                        raise ValueError("المبلغ الجديد مطلوب.")
                    
                    new_amount = Decimal(str(new_amount_str))
                    if new_amount <= Decimal("0.00"):
                        raise ValueError("المبلغ الجديد يجب أن يكون أكبر من الصفر.")
                    old_amount = deposit.final_amount
                    diff_amount = new_amount - old_amount
                    
                    if diff_amount == 0:
                        raise ValueError("لم يتم تغيير المبلغ.")

                    wallet = get_or_create_wallet(deposit.user)
                    if deposit.currency.code == wallet.currency.code:
                        wallet_diff = diff_amount
                    else:
                        base_diff = deposit.currency.to_base(diff_amount, "deposit")
                        wallet_diff = wallet.currency.from_base(base_diff, "deposit")

                    if wallet_diff > 0:
                        credit_wallet(
                            wallet_id=wallet.id,
                            amount=wallet_diff,
                            reference=f"deposit_adj:{deposit.id}",
                            description=f"تصحيح مبلغ الإيداع (زيادة): {admin_note}",
                            created_by=request.user,
                            source="admin_adjustment",
                            metadata={
                                "source_amount": str(diff_amount),
                                "source_currency": deposit.currency.code,
                                "transaction_id": deposit.transaction_id,
                                "is_adjustment": True
                            }
                        )
                    else:
                        debit_wallet(
                            wallet_id=wallet.id,
                            amount=abs(wallet_diff),
                            reference=f"deposit_adj:{deposit.id}",
                            description=f"تصحيح مبلغ الإيداع (نقص): {admin_note}",
                            created_by=request.user,
                            source="admin_adjustment",
                            metadata={
                                "source_amount": str(diff_amount),
                                "source_currency": deposit.currency.code
                            }
                        )

                    deposit.final_amount = new_amount
                    deposit.wallet_amount += wallet_diff
                    if admin_note:
                        deposit.admin_note = f"{deposit.admin_note or ''}\n[تصحيح {timezone.now().strftime('%Y-%m-%d %H:%M')}]: {admin_note}"
                    deposit.save()
                    
                    send_financial_notification(
                        user=deposit.user,
                        title="تعديل في مبلغ إيداع سابق",
                        body=f"تم تعديل المبلغ المعتمد للإيداع رقم {deposit.id}. القيمة الجديدة: {deposit.final_amount:,.2f} {deposit.currency.code}. تم تعديل رصيد محفظتك بفرق: {wallet_diff:,.2f} {wallet.currency.code}."
                    )
                    
                    messages.success(request, f"تم تصحيح المبلغ بنجاح. الفرق: {wallet_diff:,.2f} {wallet.currency.code}")
            return redirect("control_deposits")
        except Exception as e:
            messages.error(request, f"خطأ: {str(e)}")
            return redirect("control_deposit_detail", pk=pk)
        
    user_wallet_balance = Decimal("0.00")
    try:
        user_wallet = get_or_create_wallet(deposit.user)
        user_wallet_balance = user_wallet.available_balance
    except Exception:
        pass

    provider_invoice = None
    try:
        meta = deposit.metadata if isinstance(deposit.metadata, dict) else {}
        shamcash_bill = deposit.shamcash_bills.order_by("-created_at").first() if hasattr(deposit, "shamcash_bills") else None
        mtn_inv = deposit.mtn_pay_invoices.select_related("terminal").order_by("-created_at").first() if hasattr(deposit, "mtn_pay_invoices") else None
        syr_tx = deposit.syriatel_cash_transactions.select_related("config").order_by("-created_at").first() if hasattr(deposit, "syriatel_cash_transactions") else None

        if shamcash_bill:
            sc_status_map = {1: "بانتظار الدفع", 2: "مستردة", 3: "منتهية الصلاحية", 4: "مدفوعة بنجاح", 5: "مستردة جزئياً"}
            refund_rec = shamcash_bill.refunds.order_by("-created_at").first() if hasattr(shamcash_bill, "refunds") else None
            provider_invoice = {
                "provider_name": "شام كاش (ShamCash)",
                "invoice_no": shamcash_bill.bill_no,
                "gateway_tx_id": shamcash_bill.tran_id or meta.get("refund_gateway_tx_id") or "",
                "amount_display": f"{shamcash_bill.amount} {shamcash_bill.currency_code}",
                "status_label": sc_status_map.get(shamcash_bill.status_id, shamcash_bill.status_name),
                "is_refunded": shamcash_bill.status_id in (2, 5) or bool(meta.get("refunded")),
                "created_at": shamcash_bill.created_at,
                "payment_url": shamcash_bill.payment_url or "",
                "refund_tx_id": (refund_rec.tran_id if refund_rec and refund_rec.tran_id else meta.get("refund_gateway_tx_id")) or "",
            }
        elif mtn_inv:
            mtn_ref = mtn_inv.refunds.order_by("-created_at").first() if hasattr(mtn_inv, "refunds") else None
            provider_invoice = {
                "provider_name": "MTN كاش موبايل (MTNPay)",
                "invoice_no": str(mtn_inv.invoice_number),
                "terminal_id": getattr(mtn_inv.terminal, "terminal_id", "") if mtn_inv.terminal else "",
                "gateway_tx_id": str(mtn_ref.refund_invoice) if mtn_ref else (meta.get("refund_gateway_tx_id") or ""),
                "amount_display": f"{mtn_inv.amount_major} SYP",
                "status_label": mtn_inv.get_status_code_display(),
                "is_refunded": bool(mtn_inv.is_refunded or meta.get("refunded")),
                "created_at": mtn_inv.created_at,
                "refund_tx_id": str(mtn_ref.refund_invoice) if mtn_ref else (meta.get("refund_gateway_tx_id") or ""),
            }
        elif syr_tx:
            provider_invoice = {
                "provider_name": "سيريتل كاش (Syriatel Cash)",
                "invoice_no": str(syr_tx.transaction_id),
                "terminal_id": syr_tx.merchant_msisdn or "",
                "gateway_tx_id": str(syr_tx.transaction_id),
                "amount_display": f"{syr_tx.amount} SYP",
                "status_label": syr_tx.get_status_display(),
                "is_refunded": bool(meta.get("refunded")),
                "created_at": syr_tx.created_at,
                "refund_tx_id": meta.get("refund_gateway_tx_id") or "",
            }
        elif meta.get("paymera_payment_id") or (deposit.gateway_payment_id and not str(deposit.gateway_payment_id).startswith("DEP-")):
            provider_invoice = {
                "provider_name": deposit.payment_method.name if deposit.payment_method else "بوابة الدفع",
                "invoice_no": meta.get("paymera_payment_id") or deposit.gateway_payment_id,
                "gateway_tx_id": meta.get("refund_gateway_tx_id") or deposit.gateway_payment_id or "",
                "amount_display": f"{deposit.amount} {deposit.currency.code}",
                "status_label": "مستردة" if meta.get("refunded") else deposit.get_status_display(),
                "is_refunded": bool(meta.get("refunded")),
                "created_at": deposit.created_at,
                "refund_tx_id": meta.get("refund_gateway_tx_id") or "",
            }
    except Exception:
        provider_invoice = None

    return render(request, "site/control_deposit_detail.html", {
        "deposit": deposit,
        "user_wallet_balance": user_wallet_balance,
        "provider_invoice": provider_invoice,
    })

@login_required
def dashboard_deposit_refund_request(request, pk):
    """
    Allows a customer to request a refund for an approved/completed deposit.
    Verifies that the customer has sufficient wallet balance to cover the deposit reversal.
    """
    from decimal import Decimal
    from apps.payments.models import DepositRequest
    from apps.wallets.services import get_or_create_wallet, hold_funds, WalletError
    from apps.notifications.services import notify_staff

    if request.method != "POST":
        return redirect("dashboard_deposits")

    next_target = (request.POST.get("next") or "").strip()
    redirect_to = "dashboard_wallet" if next_target == "wallet" else "dashboard_deposits"

    deposit = get_object_or_404(DepositRequest, pk=pk, user=request.user)

    if deposit.status != DepositRequest.Status.COMPLETED:
        messages.error(request, "لا يمكن طلب استرداد إيداع غير مكتمل.")
        return redirect(redirect_to)

    meta = dict(deposit.metadata or {})
    if meta.get("refunded") or meta.get("refund_status") == "approved":
        messages.error(request, "تمت الموافقة على استرداد هذا الإيداع مسبقاً.")
        return redirect(redirect_to)

    if meta.get("refund_requested") and meta.get("refund_status") == "pending":
        messages.info(request, "طلب استرداد هذا الإيداع قيد المراجعة بالفعل من قبل الإدارة.")
        return redirect(redirect_to)

    reason = request.POST.get("refund_reason", "").strip()
    if not reason:
        messages.error(request, "يرجى توضيح سبب طلب استرداد الإيداع.")
        return redirect(redirect_to)

    wallet = get_or_create_wallet(request.user)
    refund_wallet_amount = Decimal(str(deposit.wallet_amount or deposit.final_amount or deposit.amount))
    if wallet.available_balance < refund_wallet_amount:
        messages.error(
            request,
            f"عذراً، رصيدك المتاح حالياً في المحفظة ({wallet.available_balance:,.2f} {wallet.currency.code}) أقل من مبلغ الإيداع المطلوب استرداده ({refund_wallet_amount:,.2f} {wallet.currency.code})."
        )
        return redirect(redirect_to)

    try:
        with transaction.atomic():
            hold_funds(
                wallet_id=wallet.id,
                amount=refund_wallet_amount,
                reference=f"deposit_refund_hold:{deposit.id}",
                description=f"تجميد رصيد لطلب استرداد الإيداع #{deposit.transaction_id or str(deposit.id)[:8]}",
                created_by=request.user,
                source="deposit_refund_hold",
                reason=f"تجميد مؤقت لحين مراجعة طلب استرداد الإيداع: {reason}",
                metadata={"deposit_id": str(deposit.id), "refund_reason": reason},
            )
            meta["refund_requested"] = True
            meta["refund_status"] = "pending"
            meta["refund_reason"] = reason
            meta["refund_requested_at"] = timezone.now().isoformat()
            meta["refund_held"] = True
            meta["refund_held_amount"] = str(refund_wallet_amount)
            deposit.metadata = meta
            deposit.save(update_fields=["metadata", "updated_at"])
    except WalletError as werr:
        messages.error(request, f"تعذر تجميد الرصيد لطلب الاسترداد: {werr}")
        return redirect(redirect_to)

    try:
        notify_staff(
            title="طلب استرداد إيداع جديد (الرصيد مجمد)",
            body=f"قدم العميل {request.user.email} طلب استرداد إيداع بقيمة {deposit.amount} {deposit.currency.code} (تم تجميد {refund_wallet_amount:,.2f} {wallet.currency.code}). السبب: {reason}",
            action_url=f"/control/deposits/{deposit.id}/",
            category="financial",
            priority="high",
        )
    except Exception:
        pass

    messages.success(
        request,
        f"تم تقديم طلب استرداد الإيداع وتجميد مبلغ {refund_wallet_amount:,.2f} {wallet.currency.code} مؤقتاً لحين مراجعة الإدارة. ستتم إعادة الأموال إلى نفس البوابة فور الموافقة."
    )
    return redirect(redirect_to)


@finance_required
def control_deposit_refund_action(request, pk):
    """
    Admin action to Approve or Reject a customer deposit refund request.
    On approval: triggers real-time refund to original gateway (ShamCash, Paymera, etc.)
    and debits customer wallet.
    """
    from apps.payments.models import DepositRequest
    from apps.orders.services import process_deposit_refund_to_gateway
    from apps.notifications.services import notify_user

    if request.method != "POST":
        return redirect("control_orders")

    deposit = get_object_or_404(DepositRequest, pk=pk)
    action = request.POST.get("action", "").strip()
    next_url = request.POST.get("next") or request.META.get("HTTP_REFERER") or "/control/orders/?status=refund_pending"

    if action == "approve":
        otp = request.POST.get("otp", "").strip() or None
        reason = request.POST.get("refund_reason") or deposit.metadata.get("refund_reason", "")
        try:
            success, message = process_deposit_refund_to_gateway(
                deposit=deposit,
                actor=request.user,
                reason=reason,
                otp=otp
            )
            if success:
                messages.success(request, message)
            else:
                messages.error(request, message)
        except Exception as exc:
            logger.exception("Failed to approve deposit refund for deposit %s", deposit.id)
            messages.error(request, f"حدث خطأ أثناء تنفيذ استرداد الإيداع: {exc}")

    elif action == "reject":
        from apps.wallets.services import get_or_create_wallet, unhold_funds
        reject_reason = request.POST.get("reject_reason", "").strip() or "تم رفض طلب الاسترداد من قبل الإدارة."
        meta = dict(deposit.metadata or {})
        with transaction.atomic():
            if meta.get("refund_held"):
                held_amt = Decimal(str(meta.get("refund_held_amount") or deposit.wallet_amount or deposit.final_amount or deposit.amount))
                wallet = get_or_create_wallet(deposit.user)
                if held_amt > 0 and wallet.held_balance >= held_amt:
                    unhold_funds(
                        wallet_id=wallet.id,
                        amount=held_amt,
                        reference=f"deposit_refund_reject:{deposit.id}",
                        description=f"فك تجميد الرصيد بعد رفض طلب استرداد الإيداع #{deposit.transaction_id or str(deposit.id)[:8]}",
                        created_by=request.user,
                        source="deposit_refund_reject",
                        reason=reject_reason,
                        metadata={"deposit_id": str(deposit.id)},
                    )
                meta["refund_held"] = False

            meta["refund_status"] = "rejected"
            meta["refund_rejected_at"] = timezone.now().isoformat()
            meta["refund_rejected_by"] = getattr(request.user, "email", str(request.user))
            meta["refund_reject_reason"] = reject_reason
            deposit.metadata = meta
            deposit.admin_note = (deposit.admin_note or "") + f"\n[رفض استرداد إيداع]: تم الرفض في {timezone.now().strftime('%Y-%m-%d %H:%M')} بواسطة {getattr(request.user, 'email', 'مشرف')}. السبب: {reject_reason}."
            deposit.save(update_fields=["metadata", "admin_note", "updated_at"])

        try:
            notify_user(
                user=deposit.user,
                title="تم رفض طلب استرداد الإيداع وفك تجميد الرصيد",
                body=f"نأسف، تم رفض طلب استرداد الإيداع بقيمة {deposit.amount} {deposit.currency.code} وتمت إعادة الرصيد المجمد إلى محفظتك المتاحة. السبب: {reject_reason}",
                action_url="/dashboard/deposits/",
                category="financial",
                priority="high",
            )
        except Exception:
            pass

        messages.info(request, f"تم رفض طلب استرداد الإيداع للعملية #{deposit.transaction_id} وفك تجميد الرصيد وإعادته لمحفظة العميل.")
    else:
        messages.error(request, "إجراء غير صالح.")

    return redirect(next_url)

@finance_required
def control_withdrawal_detail(request, pk):
    qs = WithdrawalRequest.objects.select_related('user', 'payment_method')
    if getattr(request, "store", None) and not request.user.is_superuser:
        qs = qs.filter(store=request.store)
    withdrawal = get_object_or_404(qs, pk=pk)
    if request.method == "POST":
        action = request.POST.get("action")
        admin_note = request.POST.get("admin_note", "")
        proof_image = request.FILES.get("proof_image")
        proof_file = request.FILES.get("proof_file")
        
        try:
            with transaction.atomic():
                if action == "process":
                    withdrawal.status = WithdrawalRequest.Status.PROCESSING
                elif action == "approve":
                    withdrawal.status = WithdrawalRequest.Status.APPROVED
                elif action == "complete":
                    if withdrawal.status != WithdrawalRequest.Status.COMPLETED:
                        finalize_withdrawal(
                            wallet_id=withdrawal.user.wallet.id,
                            amount=withdrawal.wallet_amount,
                            reference=f"with:{withdrawal.id}",
                            description=f"Withdrawal completed via {withdrawal.payment_method.name}",
                            created_by=request.user,
                            metadata={
                                "transaction_id": withdrawal.transaction_id
                            }
                        )
                        withdrawal.status = WithdrawalRequest.Status.COMPLETED
                        withdrawal.reviewed_at = timezone.now()
                elif action == "reject":
                    if withdrawal.status in [WithdrawalRequest.Status.COMPLETED, WithdrawalRequest.Status.CANCELLED, WithdrawalRequest.Status.REJECTED]:
                        raise ValueError("لا يمكن رفض طلب منتهي.")
                    
                    if withdrawal.status != WithdrawalRequest.Status.REJECTED:
                        release_funds(
                            wallet_id=withdrawal.user.wallet.id,
                            amount=withdrawal.wallet_amount,
                            reference=f"with:{withdrawal.id}",
                            description="Withdrawal rejected",
                            created_by=request.user,
                            metadata={
                                "transaction_id": withdrawal.transaction_id
                            }
                        )
                        
                        # Reverse daily usage on rejection
                        try:
                            amount_in_usd = withdrawal.currency.to_base(withdrawal.amount, "withdraw")
                            withdrawal.user.add_withdrawal_usage(-amount_in_usd)
                            withdrawal.payment_method.add_withdrawal_usage(-amount_in_usd)
                        except: pass

                        withdrawal.status = WithdrawalRequest.Status.REJECTED
                        withdrawal.reviewed_at = timezone.now()

                elif action == "correct":
                    if withdrawal.status != WithdrawalRequest.Status.COMPLETED:
                        raise ValueError("يمكن تصحيح الطلبات المكتملة فقط.")

                    new_amount_str = request.POST.get("new_amount")
                    if not new_amount_str:
                        raise ValueError("المبلغ الجديد مطلوب.")

                    new_amount = Decimal(str(new_amount_str))
                    if new_amount <= Decimal("0.00"):
                        raise ValueError("المبلغ الجديد يجب أن يكون أكبر من الصفر.")
                    old_amount = withdrawal.amount
                    diff_amount = new_amount - old_amount

                    if diff_amount == 0:
                        raise ValueError("لم يتم تغيير المبلغ.")

                    wallet = get_or_create_wallet(withdrawal.user)
                    # Calculate wallet difference (how much MORE or LESS to debit)
                    wallet_diff = withdrawal.currency.to_base(diff_amount, "withdraw")

                    if wallet_diff > 0:
                        # User withdrew MORE than originally thought -> debit MORE
                        debit_wallet(
                            wallet_id=wallet.id,
                            amount=wallet_diff,
                            reference=f"with_adj:{withdrawal.id}",
                            description=f"تصحيح مبلغ السحب (زيادة): {admin_note}",
                            created_by=request.user,
                            source="admin_adjustment"
                        )
                    else:
                        # User withdrew LESS than originally thought -> credit BACK
                        credit_wallet(
                            wallet_id=wallet.id,
                            amount=abs(wallet_diff),
                            reference=f"with_adj:{withdrawal.id}",
                            description=f"تصحيح مبلغ السحب (نقص): {admin_note}",
                            created_by=request.user,
                            source="admin_adjustment"
                        )

                    withdrawal.amount = new_amount
                    withdrawal.wallet_amount += wallet_diff
                    if admin_note:
                        withdrawal.admin_note = f"{withdrawal.admin_note or ''}\n[تصحيح {timezone.now().strftime('%Y-%m-%d %H:%M')}]: {admin_note}"
                    withdrawal.save()

                    send_financial_notification(
                        user=withdrawal.user,
                        title="تعديل في مبلغ سحب مكتمل",
                        body=f"تم تعديل المبلغ المرسل للسحب رقم {withdrawal.id}. القيمة النهائية: {withdrawal.amount:,.2f} {withdrawal.currency.code}. تم تعديل رصيد محفظتك بفرق: {-wallet_diff:,.2f} {wallet.currency.code}."
                    )
                    messages.success(request, f"تم تصحيح السحب بنجاح. الفرق: {-wallet_diff:,.2f} {wallet.currency.code}")
                
                if admin_note: withdrawal.admin_note = admin_note
                if proof_image: withdrawal.proof_image = proof_image
                if proof_file: withdrawal.proof_file = proof_file
                withdrawal.reviewed_by = request.user
                withdrawal.save()
                messages.success(request, f"تم تحديث حالة الطلب إلى {withdrawal.get_status_display()}")
                
                # Send Notification
                send_financial_notification(
                    user=withdrawal.user,
                    title=f"تحديث طلب السحب #{withdrawal.id}",
                    body=f"تم تغيير حالة طلب السحب الخاص بك إلى: {withdrawal.get_status_display()}. ملاحظة الإدارة: {withdrawal.admin_note or 'لا يوجد'}",
                )
            return redirect("control_withdrawals")
        except Exception as e:
            messages.error(request, f"خطأ: {str(e)}")
            return redirect("control_withdrawal_detail", pk=pk)
        
    return render(request, "site/control_withdrawal_detail.html", {"withdrawal": withdrawal})

@support_required
def control_kycs_list(request):
    from apps.common.countries import COUNTRIES
    store = getattr(request, "store", None)

    if request.method == "POST":
        action = request.POST.get("action")
        if action == "manual_verify":
            user_id = request.POST.get("user_id")
            if not user_id:
                messages.error(request, "يرجى تحديد المستخدم المطلوب توثيقه.")
                return redirect("control_kycs_list")

            if store:
                target_user = get_object_or_404(User, id=user_id, store=store)
            else:
                target_user = get_object_or_404(User, id=user_id, store__isnull=True)

            kyc = getattr(target_user, "kyc_request", None)
            if not kyc:
                kyc = KYCRequest(user=target_user)

            first_name = request.POST.get("first_name", "").strip()
            father_name = request.POST.get("father_name", "").strip()
            last_name = request.POST.get("last_name", "").strip()
            mother_name = request.POST.get("mother_name", "").strip()
            id_number = request.POST.get("id_number", "").strip()
            nationality = request.POST.get("nationality", "").strip()
            issuing_country = request.POST.get("issuing_country", "").strip()
            document_type = request.POST.get("document_type", "").strip()
            gender = request.POST.get("gender", "").strip()
            place_of_birth = request.POST.get("place_of_birth", "").strip()
            current_residence = request.POST.get("current_residence", "").strip()
            dob_str = request.POST.get("date_of_birth", "").strip()

            if first_name:
                kyc.first_name = first_name
            elif not kyc.first_name and target_user.first_name:
                kyc.first_name = target_user.first_name

            if father_name:
                kyc.father_name = father_name
            if last_name:
                kyc.last_name = last_name
            elif not kyc.last_name and target_user.last_name:
                kyc.last_name = target_user.last_name

            if mother_name:
                kyc.mother_name = mother_name

            if id_number:
                dup = KYCRequest.objects.filter(id_number__iexact=id_number)
                if kyc.pk:
                    dup = dup.exclude(pk=kyc.pk)
                if dup.exists():
                    messages.error(request, f"رقم الهوية / الوثيقة '{id_number}' مسجل مسبقاً لمستخدم آخر.")
                    return redirect("control_kycs_list")
                kyc.id_number = id_number
            else:
                if not kyc.id_number:
                    kyc.id_number = None

            if nationality:
                kyc.nationality = nationality
            elif not kyc.nationality:
                kyc.nationality = "SA"

            if issuing_country:
                kyc.issuing_country = issuing_country
            elif not kyc.issuing_country:
                kyc.issuing_country = kyc.nationality or "SA"

            if document_type:
                kyc.document_type = document_type
            elif not kyc.document_type:
                kyc.document_type = KYCRequest.DocumentType.NATIONAL_ID

            if gender:
                kyc.gender = gender
            if place_of_birth:
                kyc.place_of_birth = place_of_birth
            if current_residence:
                kyc.current_residence = current_residence
            if dob_str:
                try:
                    kyc.date_of_birth = dob_str
                except Exception:
                    pass

            # Handle document image uploads if provided by admin
            if 'identity_front' in request.FILES:
                kyc.identity_front = request.FILES['identity_front']
            if 'identity_back' in request.FILES:
                kyc.identity_back = request.FILES['identity_back']
            if 'selfie_verification' in request.FILES:
                kyc.selfie_verification = request.FILES['selfie_verification']

            kyc.status = KYCRequest.Status.APPROVED
            kyc.reviewed_by = request.user
            kyc.reviewed_at = timezone.now()
            kyc.rejection_reason = ""
            kyc.save()

            target_user.is_kyc_verified = True

            name_parts = [p for p in [kyc.first_name, kyc.father_name, kyc.last_name] if p and p.strip()]
            if name_parts:
                target_user.first_name = " ".join(name_parts)
                target_user.last_name = ""

            dep_limit = request.POST.get("deposit_limit", "").strip()
            with_limit = request.POST.get("withdrawal_limit", "").strip()
            if dep_limit or with_limit:
                if dep_limit:
                    try:
                        target_user.daily_deposit_limit = Decimal(dep_limit)
                    except Exception:
                        pass
                if with_limit:
                    try:
                        target_user.daily_withdrawal_limit = Decimal(with_limit)
                    except Exception:
                        pass
                target_user.has_custom_limits = True
            elif not target_user.has_custom_limits:
                kyc_settings = KYCSettings.get_settings()
                target_user.daily_deposit_limit = kyc_settings.verified_daily_deposit_limit
                target_user.daily_withdrawal_limit = kyc_settings.verified_daily_withdrawal_limit

            target_user.save()

            try:
                from apps.accounts.services import send_kyc_status_email
                send_kyc_status_email(target_user, 'approved')
            except Exception:
                pass

            try:
                notify_user(
                    user=target_user,
                    title="✅ تم توثيق حسابك يدوياً",
                    body="تهانينا، تم توثيق حسابك بنجاح من قبل الإدارة. يمكنك الآن الاستمتاع بحدود مالية ومزايا الحساب الموثق.",
                    action_url="/dashboard/",
                    category='kyc',
                    priority=Notification.Priority.HIGH
                )
            except Exception:
                pass

            messages.success(request, f"تم التوثيق اليدوي لحساب {target_user.email} بنجاح وتفعيل الحدود المالية.")

            if request.POST.get("redirect_to_detail"):
                return redirect("control_kyc_detail", pk=kyc.pk)

            return redirect("control_kycs_list")

    q = request.GET.get('q', '')
    status = request.GET.get('status', '') # This will refer to user.is_kyc_verified or kyc_request.status
    
    if store:
        users = User.objects.filter(store=store).select_related('kyc_request').all().order_by('-date_joined')
    else:
        users = User.objects.filter(store__isnull=True).select_related('kyc_request').all().order_by('-date_joined')
    
    if q:
        users = users.filter(
            Q(email__icontains=q) | 
            Q(first_name__icontains=q) | 
            Q(last_name__icontains=q) |
            Q(kyc_request__id_number__icontains=q)
        )
    
    if status == "verified":
        users = users.filter(is_kyc_verified=True)
    elif status == "pending":
        users = users.filter(kyc_request__status=KYCRequest.Status.PENDING)
    elif status == "unverified":
        users = users.filter(is_kyc_verified=False).exclude(kyc_request__status=KYCRequest.Status.PENDING)
    elif status == "rejected":
        users = users.filter(kyc_request__status=KYCRequest.Status.REJECTED)
        
    return render(request, "site/control_kycs_list.html", {
        "users": users, 
        "unverified_users": users.filter(is_kyc_verified=False)[:100],
        "countries": COUNTRIES,
        "document_types": KYCRequest.DocumentType.choices,
        "genders": KYCRequest.Gender.choices,
        "query": q, 
        "status_filter": status,
        "kyc_status_choices": [
            ("verified", "موثق"),
            ("pending", "قيد المراجعة"),
            ("unverified", "غير موثق"),
            ("rejected", "مرفوض"),
        ]
    })

@support_required
def control_kyc_detail(request, pk):
    store = getattr(request, "store", None)
    if store:
        kyc = get_object_or_404(KYCRequest.objects.select_related('user'), pk=pk, user__store=store)
    else:
        kyc = get_object_or_404(KYCRequest.objects.select_related('user'), pk=pk, user__store__isnull=True)
    # Pass is_admin=True to allow optional images during updates
    form = KYCRequestForm(request.POST or None, request.FILES or None, instance=kyc, is_admin=True)
    payment_methods = PaymentMethod.objects.filter(is_active=True).order_by("display_order")

    if request.method == "POST":
        action = request.POST.get("action")

        # 1. Update Personal Info (Including Images)
        if action == "update_info" and form.is_valid():
            form.save()
            messages.success(request, "تم تحديث بيانات التوثيق والملفات المرفقة بنجاح.")
            return redirect("control_kyc_detail", pk=pk)

        # 2. Update Limits
        if action == "update_limits":
            u = kyc.user
            u.daily_deposit_limit = Decimal(request.POST.get("global_deposit_limit", u.daily_deposit_limit))
            u.daily_withdrawal_limit = Decimal(request.POST.get("global_withdrawal_limit", u.daily_withdrawal_limit))

            # Custom per-method limits
            limits = u.custom_payment_limits or {}
            for method in payment_methods:
                m_id = str(method.id)
                dep = request.POST.get(f"method_dep_{m_id}")
                withd = request.POST.get(f"method_with_{m_id}")

                if dep or withd:
                    limits[m_id] = {
                        "deposit": dep if dep else None,
                        "withdraw": withd if withd else None
                    }
                elif m_id in limits:
                    del limits[m_id]

            u.custom_payment_limits = limits
            u.has_custom_limits = True if limits else False
            u.save()
            messages.success(request, "تم تحديث الحدود المالية بنجاح.")
            return redirect("control_kyc_detail", pk=pk)

        # 3. Final Decisions
        admin_note = request.POST.get("rejection_reason", "")
        if action == "approve":
            kyc.status = KYCRequest.Status.APPROVED
            kyc.user.is_kyc_verified = True
            
            # Update User Display Name: First Father Last (with spaces) only if name parts exist
            name_parts = [p for p in [kyc.first_name, kyc.father_name, kyc.last_name] if p and p.strip()]
            if name_parts:
                kyc.user.first_name = " ".join(name_parts)
                kyc.user.last_name = "" # Clear last name to avoid duplication in some templates
            
            # Apply global limits if user doesn't have custom ones
            if not kyc.user.has_custom_limits:
                kyc_settings = KYCSettings.get_settings()
                kyc.user.daily_deposit_limit = kyc_settings.verified_daily_deposit_limit
                kyc.user.daily_withdrawal_limit = kyc_settings.verified_daily_withdrawal_limit
            
            kyc.user.save()
            
            # Send Email Notification
            from apps.accounts.services import send_kyc_status_email
            send_kyc_status_email(kyc.user, 'approved')
            notify_user(
                user=kyc.user,
                title="✅ تم توثيق حسابك",
                body="تهانينا، تمت الموافقة على طلب توثيق هويتك بنجاح. يمكنك الآن الاستمتاع بحدود مالية أعلى.",
                action_url="/dashboard/",
                category='kyc',
                priority=Notification.Priority.HIGH
            )

            messages.success(request, f"تم توثيق حساب {kyc.user.email} بنجاح، وتحديث الاسم المعروض والحدود المالية.")
        elif action == "reject":
            kyc.status = KYCRequest.Status.REJECTED
            kyc.rejection_reason = admin_note
            kyc.user.is_kyc_verified = False

            # Reset to unverified limits if no custom limits
            if not kyc.user.has_custom_limits:
                kyc_settings = KYCSettings.get_settings()
                kyc.user.daily_deposit_limit = kyc_settings.unverified_daily_deposit_limit
                kyc.user.daily_withdrawal_limit = kyc_settings.unverified_daily_withdrawal_limit

            kyc.user.save()

            # Send Email Notification
            from apps.accounts.services import send_kyc_status_email
            send_kyc_status_email(kyc.user, 'rejected', reason=admin_note)
            notify_user(
                user=kyc.user,
                title="❌ تحديث بشأن طلب التوثيق",
                body=f"نعتذر، تم رفض طلب توثيق هويتك. السبب: {admin_note}",
                action_url="/dashboard/verification/",
                category='kyc',
                priority=Notification.Priority.HIGH
            )

            messages.warning(request, f"تم رفض طلب توثيق {kyc.user.email}.")

        elif action == "unverify":
            kyc.status = KYCRequest.Status.REJECTED
            kyc.user.is_kyc_verified = False
            
            # Reset to unverified limits
            if not kyc.user.has_custom_limits:
                kyc_settings = KYCSettings.get_settings()
                kyc.user.daily_deposit_limit = kyc_settings.unverified_daily_deposit_limit
                kyc.user.daily_withdrawal_limit = kyc_settings.unverified_daily_withdrawal_limit
                
            kyc.user.save()
            messages.info(request, "تم إلغاء توثيق الحساب وإعادة الحدود للمستوى الأساسي.")
        elif action == "revert":
            kyc.status = KYCRequest.Status.PENDING
            kyc.save()
            messages.info(request, "تمت إعادة الطلب لحالة قيد المراجعة.")

        kyc.reviewed_by = request.user
        kyc.reviewed_at = timezone.now()
        kyc.save()
        return redirect("control_kycs_list")

    return render(request, "site/control_kyc_detail.html", {
        "kyc": kyc, 
        "form": form,
        "payment_methods": payment_methods
    })

@kyc_required
def control_kyc_settings(request):
    if getattr(request, "store", None):
        messages.error(request, "غير مسموح للمتاجر الفرعية الوصول لإعدادات التوثيق العامة للمنصة.")
        return redirect("control_dashboard")
    obj = KYCSettings.get_settings()
    form = KYCSettingsForm(request.POST or None, instance=obj)
    
    if request.method == "POST":
        action = request.POST.get("action")
        if action == "unblock_country":
            code = request.POST.get("country_code")
            if code and code in obj.restricted_countries:
                new_list = [c for c in obj.restricted_countries if c != code]
                obj.restricted_countries = new_list
                obj.save()
                messages.success(request, f"تم إلغاء حظر الدولة ({code}) بنجاح.")
            return redirect("control_kyc_settings")
        
        elif action == "block_country":
            code = request.POST.get("country_code")
            if code:
                current_list = list(obj.restricted_countries or [])
                if code not in current_list:
                    current_list.append(code)
                    obj.restricted_countries = current_list
                    obj.save()
                    messages.success(request, "تمت إضافة الدولة لقائمة الحظر.")
            return redirect("control_kyc_settings")
            
        if form.is_valid():
            form.save()
            messages.success(request, "تم حفظ الإعدادات بنجاح.")
            return redirect("control_kyc_settings")
            
    return render(request, "site/control_kyc_settings.html", {"form": form, "settings": obj})

@support_required
def control_order_detail(request, pk):
    qs = Order.all_objects.select_related('customer')
    if getattr(request, "store", None) and not request.user.is_superuser:
        qs = qs.filter(store=request.store)
    order = get_object_or_404(qs, pk=pk)
    if request.method == "POST":
        action = request.POST.get("action")
        if action == "update_status":
            old_status = order.status
            new_status = request.POST.get("status")
            order.status = new_status
            order.save()
            OrderLog.objects.create(order=order, status=order.status, note=request.POST.get("admin_note", ""), created_by=request.user)
            
            if order.status in [Order.Status.REFUNDED, Order.Status.CANCELLED] and old_status not in [Order.Status.REFUNDED, Order.Status.CANCELLED]:
                refund_target = request.POST.get("refund_target", "gateway")
                otp = request.POST.get("paymera_otp")
                admin_note = request.POST.get("admin_note", "إلغاء/استرداد الطلب عبر لوحة الإدارة")
                if refund_target == "wallet":
                    from apps.orders.services import process_order_refund_to_wallet
                    refunded, refund_msg = process_order_refund_to_wallet(
                        order, actor=request.user, old_status=old_status, source="explicit_wallet_choice", reason=admin_note
                    )
                else:
                    from apps.orders.services import process_order_refund_to_gateway
                    refunded, refund_msg = process_order_refund_to_gateway(
                        order, actor=request.user, reason=admin_note, otp=otp
                    )
                if refunded:
                    messages.success(request, refund_msg)
                else:
                    messages.info(request, refund_msg)
            
            messages.success(request, f"تم تحديث حالة الطلب إلى: {order.get_status_display()}")
            
            # Notify user
            try:
                if order.customer:
                    notify_user(
                        user=order.customer,
                        title="تحديث حالة الطلب",
                        body=f"تم تغيير حالة طلبك رقم #{order.number} إلى: {order.get_status_display()}",
                        action_url=f"/dashboard/orders/{order.id}/",
                        category="orders"
                    )
            except: pass
            return redirect("control_order_detail", pk=pk)
        elif action == "approve_refund":
            from apps.orders.services import process_order_refund_to_gateway
            admin_note = request.POST.get("admin_note", "").strip() or order.metadata.get("refund_reason") or "موافقة الإدارة على طلب استرداد الأموال"
            otp = request.POST.get("paymera_otp")
            refunded, refund_msg = process_order_refund_to_gateway(order, actor=request.user, reason=admin_note, otp=otp)
            if refunded:
                meta = dict(order.metadata or {})
                meta["refund_status"] = "approved"
                meta["refund_approved_at"] = timezone.now().isoformat()
                meta["refund_approved_by"] = getattr(request.user, "email", str(request.user))
                order.metadata = meta
                order.save(update_fields=["metadata", "updated_at"])
                messages.success(request, refund_msg)
            else:
                messages.error(request, refund_msg)
            return redirect("control_order_detail", pk=pk)
        elif action == "reject_refund":
            rejection_reason = request.POST.get("rejection_reason", "").strip() or "لم يتم استيفاء شروط الاسترداد الخاصة بالمنصة"
            meta = dict(order.metadata or {})
            meta["refund_status"] = "rejected"
            meta["refund_rejected_at"] = timezone.now().isoformat()
            meta["refund_rejection_reason"] = rejection_reason
            meta["refund_rejected_by"] = getattr(request.user, "email", str(request.user))
            order.metadata = meta
            order.save(update_fields=["metadata", "updated_at"])
            OrderLog.objects.create(
                order=order,
                status=order.status,
                note=f"تم رفض طلب استرداد الأموال بواسطة الإدارة. السبب: {rejection_reason}",
                created_by=request.user,
            )
            try:
                notify_user(
                    user=order.customer,
                    title="رفض طلب استرداد الأموال",
                    body=f"تم رفض طلب استرداد الأموال الخاص بطلبك رقم #{order.number}. السبب: {rejection_reason}",
                    action_url=f"/dashboard/orders/{order.id}/",
                    category="orders",
                )
            except Exception:
                pass
            messages.info(request, "تم رفض طلب استرداد الأموال وإخطار العميل بالسبب.")
            return redirect("control_order_detail", pk=pk)
        elif action == "shamcash_refund":
            from apps.orders.services import process_order_refund_to_shamcash
            refund_reason = request.POST.get("refund_reason") or "استرداد الأموال إلى حساب شام كاش بواسطة الإدارة"
            success, msg = process_order_refund_to_shamcash(order, actor=request.user, reason=refund_reason)
            if success:
                messages.success(request, msg)
            else:
                messages.error(request, msg)
            return redirect("control_order_detail", pk=pk)
        elif action == "instant_gateway_refund":
            from apps.orders.services import process_order_refund_to_gateway
            refund_reason = request.POST.get("refund_reason") or "استرداد فوري للأموال عبر بوابة الدفع بواسطة الإدارة"
            otp = request.POST.get("paymera_otp")
            success, msg = process_order_refund_to_gateway(order, actor=request.user, reason=refund_reason, otp=otp)
            if success:
                messages.success(request, msg)
            else:
                messages.error(request, msg)
            return redirect("control_order_detail", pk=pk)
        elif action == "paymera_refund_card":
            from apps.orders.services import process_order_refund_to_paymera
            refund_reason = request.POST.get("refund_reason") or "طلب استرداد الأموال إلى البطاقة البنكية عبر بوابة بيميرا"
            otp = request.POST.get("paymera_otp")
            success, msg = process_order_refund_to_paymera(order, actor=request.user, reason=refund_reason, otp=otp)
            if success:
                messages.success(request, msg)
            else:
                messages.error(request, msg)
            return redirect("control_order_detail", pk=pk)
        elif action == "update_fulfillment":
            keys = request.POST.getlist("ff_key[]")
            vals = request.POST.getlist("ff_value[]")
            fulfillment_data = {}
            for k, v in zip(keys, vals):
                if k.strip(): fulfillment_data[k.strip()] = v
            order.fulfillment_data = fulfillment_data
            order.save()
        elif action == "check_provider_status":
            from apps.orders.sync_service import sync_single_order_status
            changed, order, current_status = sync_single_order_status(
                order, actor=request.user, note_prefix="فحص يدوي من الإدارة"
            )
            if changed:
                messages.success(request, f"تم تحديث حالة الطلب من المزود إلى: {order.get_status_display()}")
            else:
                messages.info(request, f"حالة الطلب لدى المزود حالياً هي: {order.get_status_display()}")
            return redirect("control_order_detail", pk=pk)
        elif action == "retry_provider_order":
            first_item = order.items.first()
            if not first_item or not first_item.variant:
                messages.error(request, "لا يمكن إعادة الإرسال: لا توجد باقة محددة في هذا الطلب.")
            else:
                from apps.orders.services import resolve_variant_provider_and_product
                from services.provider.manager import ProviderManager
                provider_product, profile = resolve_variant_provider_and_product(first_item.variant)
                if not provider_product or not profile:
                    messages.error(request, "فشل الربط: لم يتم العثور على منتج مطابق أو ملف مزود نشط.")
                else:
                    try:
                        import uuid
                        api_order_uuid = order.api_order_uuid or uuid.uuid4()
                        order.api_order_uuid = api_order_uuid

                        combined_params = dict(order.fulfillment_data or {})
                        if isinstance(order.metadata, dict):
                            for k, v in order.metadata.items():
                                if k not in combined_params or not combined_params[k]:
                                    combined_params[k] = v

                        sanitized_params = ProviderManager.sanitize_player_params(combined_params)

                        api_resp = ProviderManager.place_order(
                            profile=profile,
                            local_order=order,
                            provider_product=provider_product,
                            quantity=first_item.quantity,
                            player_params=sanitized_params,
                            order_uuid=api_order_uuid,
                        )
                        api_status = api_resp.get("status") or "wait"
                        api_order_id = api_resp.get("remote_order_id")
                        raw_response = api_resp.get("raw_response") or api_resp

                        fulfillment = dict(order.fulfillment_data or {})
                        fulfillment["api_status"] = api_status
                        order.api_order_id = api_order_id
                        order.fulfillment_data = fulfillment
                        order_meta = dict(order.metadata or {})
                        order_meta["api_provider"] = getattr(profile, "provider_name", "alkasr")
                        order_meta.pop("api_error", None)
                        order.metadata = order_meta
                        order.save(update_fields=["api_order_id", "fulfillment_data", "metadata", "api_order_uuid", "updated_at"])

                        from apps.orders.provider_status import apply_provider_status
                        order = apply_provider_status(
                            order,
                            api_status,
                            raw_response=raw_response,
                            actor=request.user,
                            note_prefix="إعادة إرسال يدوية بواسطة الإدارة",
                        )
                        messages.success(request, f"تم إرسال الطلب بنجاح إلى المزود (رقم العملية: {api_order_id or 'بانتظار التأكيد'}).")
                    except Exception as e:
                        messages.error(request, f"فشل الإرسال إلى المزود: {str(e)}")
        elif action == "update_shipping":
            order.shipping_carrier = request.POST.get("shipping_carrier", "").strip()
            order.tracking_number = request.POST.get("tracking_number", "").strip()
            order.save()
            OrderLog.objects.create(
                order=order,
                status=order.status,
                note=f"تم تحديث معلومات الشحن (شركة الشحن: {order.shipping_carrier}، رقم التتبع: {order.tracking_number})",
                created_by=request.user
            )
            messages.success(request, "تم تحديث معلومات الشحن.")
            try:
                notify_user(
                    user=order.customer,
                    title="تحديث معلومات الشحن",
                    body=f"تمت إضافة معلومات الشحن لطلبك رقم #{order.number}. شركة الشحن: {order.shipping_carrier}، رقم التتبع: {order.tracking_number}",
                    action_url=f"/dashboard/orders/{order.id}/",
                    category="orders"
                )
            except: pass
        elif action == "update_price":
            val = request.POST.get("total_amount", "").strip()
            if not val:
                new_total = order.total_amount
            else:
                try:
                    new_total = Decimal(val)
                    if new_total < Decimal("0.00"):
                        raise ValueError("Negative price")
                except:
                    messages.error(request, "قيمة السعر غير صالحة.")
                    return redirect("control_order_detail", pk=pk)

            old_total = order.total_amount
            diff = new_total - old_total
            
            if diff != 0:
                wallet = order.customer.wallet
                # Convert diff (USD) to wallet currency
                adj_amount = diff
                if wallet.currency.code != "USD":
                    adj_amount = wallet.currency.from_base(diff)
                
                try:
                    with transaction.atomic():
                        reason = request.POST.get("adjustment_reason", "")
                        if diff > 0:
                            # Price increased, debit user
                            desc = f"تعديل سعر الطلب #{order.number} (زيادة): من {old_total} إلى {new_total}"
                            if reason: desc += f" | السبب: {reason}"
                            debit_wallet(wallet.id, adj_amount, reference=f"order_adj:{order.id}", 
                                         description=desc, 
                                         created_by=request.user)
                        else:
                            # Price decreased, credit user
                            desc = f"تعديل سعر الطلب #{order.number} (تخفيض): من {old_total} إلى {new_total}"
                            if reason: desc += f" | السبب: {reason}"
                            credit_wallet(wallet.id, abs(adj_amount), reference=f"order_adj:{order.id}", 
                                          description=desc, 
                                          created_by=request.user)
                        
                        if not order.original_total:
                            order.original_total = old_total
                        
                        order.total_amount = new_total
                        order.price_adjustment_reason = reason
                        order.save()
                        
                        # Update order items
                        if order.items.count() == 1:
                            item = order.items.first()
                            item.total_price = new_total
                            if item.quantity == 1:
                                item.unit_price = new_total
                            item.save()

                        OrderLog.objects.create(
                            order=order, 
                            status=order.status, 
                            note=f"تم تعديل سعر الطلب بواسطة الإدارة من {old_total} إلى {new_total}. السبب: {order.price_adjustment_reason}", 
                            created_by=request.user
                        )

                        # Notify user about price adjustment
                        try:
                            notify_user(
                                user=order.customer,
                                title="تم تعديل سعر الطلب",
                                body=f"تم تعديل سعر طلبك رقم #{order.number} من قبل الإدارة. السعر الجديد: {new_total} USD. السبب: {order.price_adjustment_reason}",
                                action_url=f"/dashboard/orders/{order.id}/",
                                category="orders"
                            )
                        except: pass
                    messages.success(request, "تم تحديث سعر الطلب وتعديل رصيد المحفظة.")
                except Exception as e:
                    messages.error(request, f"فشل في تعديل الرصيد: {str(e)}")
            else:
                order.price_adjustment_reason = request.POST.get("adjustment_reason", "")
                order.save()
                messages.success(request, "تم تحديث ملاحظات تعديل السعر.")
            
        return redirect("control_order_detail", pk=pk)
    
    # Reconcile ShamCash status cleanly (checks local Webhook DB first; single getBillInfo only after >=10m)
    if order.status in (Order.Status.PENDING, Order.Status.CANCELLED) and isinstance(order.metadata, dict):
        gw_prov = (order.metadata.get("payment_provider") or order.metadata.get("payment_gateway") or "").lower()
        if gw_prov in ("sham_cash", "shamcash"):
            try:
                from apps.payments.views_shamcash import reconcile_shamcash_order_if_overdue
                reconcile_shamcash_order_if_overdue(order, force=False)
                order.refresh_from_db()
            except Exception:
                pass

    # Auto-refresh status from provider if order is still pending or processing
    if order.status in (Order.Status.PROCESSING, Order.Status.PENDING) and (order.api_order_uuid or order.api_order_id or order.provider_orders.exists()):
        try:
            from apps.orders.sync_service import sync_single_order_status
            changed, order, _ = sync_single_order_status(order, actor=None, note_prefix="تحديث تلقائي عند فتح الطلب")
        except Exception:
            pass

    internal_ff_keys = {
        "api_provider", "api_status", "api_last_response", "api_refunded",
        "raw_response", "response", "api_error"
    }
    raw_ff = order.fulfillment_data if isinstance(order.fulfillment_data, dict) else {}
    readable_ff = {}
    if isinstance(raw_ff, dict):
        for k, v in raw_ff.items():
            if k in internal_ff_keys or k.startswith("api_"):
                continue
            if isinstance(v, (dict, list)):
                from apps.orders.provider_status import extract_clean_text
                cleaned_val = extract_clean_text(v)
                if cleaned_val:
                    readable_ff[k] = cleaned_val
            else:
                readable_ff[k] = v

    meta = dict(order.metadata or {})
    provider = (meta.get("payment_provider") or "").lower()
    gw_payment_id = str(meta.get("gateway_payment_id") or "")
    is_shamcash = provider == "sham_cash" or bool(meta.get("shamcash_bill_no")) or gw_payment_id.startswith("ORD-")
    is_paymera = provider == "paymera" or bool(meta.get("paymera_payment_id")) or (bool(gw_payment_id) and not is_shamcash)

    charge_amount_syp = meta.get("syp_amount") or meta.get("gateway_charge_amount")
    exchange_rate = meta.get("exchange_rate")

    ctx = {
        "order": order,
        "mapped_metadata": order.formatted_metadata(),
        "readable_fulfillment": readable_ff,
        "is_shamcash": is_shamcash,
        "is_paymera": is_paymera,
        "gateway_info": order.gateway_info_summary,
        "gateway_invoice_url": order.gateway_invoice_url,
        "gateway_bill_no": (
            meta.get("shamcash_bill_no")
            or meta.get("bill_no")
            or meta.get("gateway_payment_id")
            or meta.get("paymera_payment_id")
            or meta.get("payment_id")
            or meta.get("transaction_id")
            or meta.get("tran_id")
            or meta.get("checkout_session_id")
            or meta.get("external_id")
            or meta.get("provider_order_id")
            or order.gateway_reference_id
            or ""
        ),
        "payment_summary": order.payment_currency_summary,
        "gateway_payment_id": gw_payment_id or meta.get("paymera_payment_id") or "",
        "gateway_rrn": meta.get("gateway_rrn") or meta.get("rrn") or "",
        "charge_amount_syp": charge_amount_syp,
        "exchange_rate": exchange_rate,
        "refund_requested": meta.get("refund_requested", False),
        "refund_reason": meta.get("refund_reason", ""),
        "refund_status": meta.get("refund_status", "pending"),
        "refund_requested_at": meta.get("refund_requested_at", ""),
        "refund_rejection_reason": meta.get("refund_rejection_reason", ""),
        "refund_approved_at": meta.get("refund_approved_at", ""),
        "refund_approved_by": meta.get("refund_approved_by", ""),
        "shamcash_refunded": meta.get("shamcash_refunded", False),
        "shamcash_refund_tran_id": meta.get("shamcash_refund_tran_id", ""),
        "shamcash_refund_timestamp": meta.get("shamcash_refund_timestamp", ""),
        "shamcash_refund_reason": meta.get("shamcash_refund_reason", ""),
    }
    return render(request, "site/control_order_detail.html", ctx)


@support_required
def control_order_status_update(request, pk):
    qs = Order.all_objects.all()
    if getattr(request, "store", None) and not request.user.is_superuser:
        qs = qs.filter(store=request.store)
    order = get_object_or_404(qs, pk=pk)
    new_status = request.POST.get("status")
    if new_status in Order.Status.values:
        old_status = order.status
        order.status = new_status
        order.save()
        OrderLog.objects.create(order=order, status=order.status, note=request.POST.get("admin_note", ""), created_by=request.user)
        if order.status in [Order.Status.REFUNDED, Order.Status.CANCELLED] and old_status not in [Order.Status.REFUNDED, Order.Status.CANCELLED]:
            refund_target = request.POST.get("refund_target", "gateway")
            otp = request.POST.get("paymera_otp")
            admin_note = request.POST.get("admin_note", "تحديث حالة الطلب عبر لوحة الإدارة")
            if refund_target == "wallet":
                from apps.orders.services import process_order_refund_to_wallet
                refunded, refund_msg = process_order_refund_to_wallet(
                    order, actor=request.user, old_status=old_status, source="explicit_wallet_choice", reason=admin_note
                )
            else:
                from apps.orders.services import process_order_refund_to_gateway
                refunded, refund_msg = process_order_refund_to_gateway(
                    order, actor=request.user, reason=admin_note, otp=otp
                )
            if refunded:
                messages.success(request, refund_msg)
            else:
                messages.info(request, refund_msg)
        messages.success(request, f"تم تحديث حالة الطلب إلى: {order.get_status_display()}")
        try:
            if order.customer:
                notify_user(
                    user=order.customer,
                    title="تحديث حالة الطلب",
                    body=f"تم تغيير حالة طلبك رقم #{order.number} إلى: {order.get_status_display()}",
                    action_url=f"/dashboard/orders/{order.id}/",
                    category="orders"
                )
        except: pass
    if getattr(request, "store", None):
        return redirect("merchant_order_detail", pk=order.pk)
    return redirect("control_order_detail", pk=order.pk)


def export_to_excel(queryset, filename, columns):
    try:
        import openpyxl
        from openpyxl.styles import Font, Alignment, PatternFill
        from io import BytesIO
        from django.http import HttpResponse

        wb = openpyxl.Workbook()
        ws = wb.active
        ws.title = "Data"
        ws.sheet_view.rightToLeft = True

        header_font = Font(bold=True, color="FFFFFF")
        header_fill = PatternFill(start_color="06b6d4", end_color="06b6d4", fill_type="solid")
        center_align = Alignment(horizontal="center", vertical="center")

        # Write Headers
        for col_idx, (header, _) in enumerate(columns, 1):
            cell = ws.cell(row=1, column=col_idx, value=header)
            cell.font = header_font
            cell.fill = header_fill
            cell.alignment = center_align

        # Write Data
        for row_idx, obj in enumerate(queryset, 2):
            for col_idx, (_, getter) in enumerate(columns, 1):
                val = getter(obj)
                ws.cell(row=row_idx, column=col_idx, value=val)

        # Auto-adjust column widths
        from openpyxl.utils import get_column_letter
        for column in ws.columns:
            max_length = 0
            column_letter = get_column_letter(column[0].column)
            for cell in column:
                try:
                    if len(str(cell.value)) > max_length:
                        max_length = len(str(cell.value))
                except: pass
            ws.column_dimensions[column_letter].width = max_length + 2

        output = BytesIO()
        wb.save(output)
        output.seek(0)

        response = HttpResponse(
            output.read(),
            content_type='application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
        )
        response['Content-Disposition'] = f'attachment; filename="{filename}_{timezone.now().strftime("%Y%m%d")}.xlsx"'
        return response
    except Exception as e:
        return HttpResponse(f"Error generating Excel: {str(e)}", status=500)

CONTROL_CUSTOM_PERMISSION_CHOICES = [
    ("orders", "إدارة الطلبات", "عرض وتحديث وتنفيذ وإلغاء الطلبات."),
    ("products", "إدارة المنتجات والتصنيفات", "إضافة وتعديل المنتجات والباقات والتصنيفات والكوبونات."),
    ("finance", "الإدارة المالية والمحافظ", "مراجعة الإيداعات والسحوبات والمحافظ وبوابات الدفع والعملات."),
    ("users", "إدارة المستخدمين", "استعراض حسابات المستخدمين وتعديل حالاتها وفئاتها."),
    ("support", "الدعم الفني والإشعارات", "المحادثات، التذاكر، الردود السريعة، والإشعارات."),
    ("settings", "إعدادات الموقع والربط", "التحكم في الميزات والربط البرمجي وإعدادات النظام."),
    ("reports", "التقارير وسجل التدقيق", "التقارير المالية، الإحصائيات، وسجلات الأمان والتدقيق."),
]


@super_admin_required
def control_user_create(request):
    """Super-admin UI to create a user with email, password, OTP exemption, and role/custom permissions."""
    store = getattr(request, "store", None)
    valid_perm_keys = {k for k, _, _ in CONTROL_CUSTOM_PERMISSION_CHOICES}
    selected_permissions = []
    form_data = {}

    if request.method == "POST":
        email = (request.POST.get("email") or "").strip().lower()
        password = request.POST.get("password") or ""
        first_name = (request.POST.get("first_name") or "").strip()
        last_name = (request.POST.get("last_name") or "").strip()
        access_level = (request.POST.get("access_level") or "customer").strip()
        custom_role = (request.POST.get("custom_role") or User.Role.MODERATOR).strip()
        otp_exempt = request.POST.get("otp_exempt") in ("1", "true", "on", "yes")
        selected_permissions = [p for p in request.POST.getlist("custom_permissions") if p in valid_perm_keys]

        form_data = {
            "email": email,
            "first_name": first_name,
            "last_name": last_name,
            "access_level": access_level,
            "custom_role": custom_role,
            "otp_exempt": otp_exempt,
        }

        if not email or "@" not in email:
            messages.error(request, "يرجى إدخال بريد إلكتروني صحيح.")
        elif len(password) < 8:
            messages.error(request, "كلمة المرور يجب ألا تقل عن 8 خانات.")
        elif access_level == "custom" and not selected_permissions:
            messages.error(request, "يرجى تحديد صلاحية واحدة على الأقل عند اختيار (صلاحيات معينة).")
        else:
            from apps.common.tenant_utils import bypass_tenant_filter
            with bypass_tenant_filter():
                exists_qs = User.all_objects.filter(email__iexact=email, store=store)
                if exists_qs.exists():
                    messages.error(request, "هذا البريد الإلكتروني مسجل مسبقاً.")
                else:
                    if access_level == "super_admin":
                        role = User.Role.SUPER_ADMIN
                        is_staff = True
                        is_superuser = True
                        custom_perms = []
                    elif access_level == "custom":
                        allowed_custom_roles = {
                            User.Role.ADMIN,
                            User.Role.MODERATOR,
                            User.Role.FINANCE,
                            User.Role.SUPPORT,
                            User.Role.EMPLOYEE,
                        }
                        role = custom_role if custom_role in allowed_custom_roles else User.Role.MODERATOR
                        is_staff = True
                        is_superuser = False
                        custom_perms = selected_permissions
                    else:
                        role = User.Role.CUSTOMER
                        is_staff = False
                        is_superuser = False
                        custom_perms = []

                    new_user = User.objects.create_user(
                        email=email,
                        password=password,
                        username=email,
                        first_name=first_name or email.split("@")[0],
                        last_name=last_name,
                        role=role,
                        is_staff=is_staff,
                        is_superuser=is_superuser,
                        is_active=True,
                        email_verified=True if otp_exempt else False,
                        otp_exempt=otp_exempt,
                        security_login_method=User.SecurityMethod.NONE if otp_exempt else User.SecurityMethod.EMAIL,
                        custom_permissions=custom_perms,
                        store=store,
                    )

                    try:
                        from apps.wallets.services import get_or_create_wallet
                        get_or_create_wallet(new_user)
                    except Exception:
                        pass

                    try:
                        from apps.common.models import SystemAuditLog
                        SystemAuditLog.objects.create(
                            actor=request.user,
                            action_type="admin_user_created",
                            description=f"إنشاء حساب جديد ({email}) بصلاحية [{access_level}] | إعفاء OTP: {otp_exempt}",
                            metadata={
                                "created_email": email,
                                "access_level": access_level,
                                "role": role,
                                "is_superuser": is_superuser,
                                "otp_exempt": otp_exempt,
                                "custom_permissions": custom_perms,
                            },
                        )
                    except Exception:
                        pass

                    messages.success(
                        request,
                        f"تم إنشاء الحساب ({email}) بنجاح!"
                        + (" (معفى من رمز OTP)" if otp_exempt else ""),
                    )
                    return redirect("control_users_list")

    return render(
        request,
        "site/control_user_create.html",
        {
            "form_data": form_data,
            "permission_choices": CONTROL_CUSTOM_PERMISSION_CHOICES,
            "selected_permissions": selected_permissions,
        },
    )


@admin_required
def control_users_list(request):
    store = getattr(request, "store", None)
    if request.method == "POST":
        action = request.POST.get("action")
        if action == "update_single_tier":
            user_id = request.POST.get("user_id")
            tier = request.POST.get("tier")
            valid_tiers = dict(User.Tier.choices)
            if tier in valid_tiers:
                qs = User.objects.filter(id=user_id) if store else User.all_objects.filter(id=user_id)
                qs.update(tier=tier)
                if request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("ajax"):
                    return JsonResponse({"status": "success", "tier": tier, "tier_display": str(valid_tiers.get(tier, tier))})
                messages.success(request, "تم تحديث فئة العميل بنجاح.")
            else:
                if request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("ajax"):
                    return JsonResponse({"status": "error", "message": "فئة غير صالحة."}, status=400)
                messages.error(request, "فئة غير صالحة.")
            return redirect(request.get_full_path())

        user_ids = request.POST.getlist("user_ids")
        if not user_ids:
            messages.warning(request, "يرجى اختيار مستخدمين لتنفيذ العملية.")
            return redirect(request.get_full_path())
        if action == "bulk_update":
            tier = request.POST.get("bulk_tier")
            valid_tiers = dict(User.Tier.choices)
            if tier in valid_tiers:
                if store:
                    User.objects.filter(id__in=user_ids, store=store).update(tier=tier)
                else:
                    User.all_objects.filter(id__in=user_ids).update(tier=tier)
                messages.success(request, f"تم تحديث فئة {len(user_ids)} مستخدم بنجاح.")
            else:
                messages.warning(request, "يرجى اختيار فئة صالحة للتحديث الجماعي.")
        return redirect(request.get_full_path())

    all_stores = request.GET.get("all_stores") == "1"
    store_filter = request.GET.get("store_id", "").strip()
    from apps.stores.models import Store
    from django.db.models import Prefetch
    all_stores_list = []

    if store:
        users = User.objects.filter(store=store).select_related("store").order_by("-date_joined")
    else:
        all_stores_list = Store.objects.all().order_by("name")
        # Use Prefetch with explicit queryset so TenantManager doesn't hide owned_stores
        owned_stores_prefetch = Prefetch("owned_stores", queryset=Store.objects.all())
        if all_stores or store_filter:
            users = User.all_objects.all().select_related("store").prefetch_related(owned_stores_prefetch).order_by("-date_joined")
            if store_filter:
                if store_filter == "main":
                    users = users.filter(store__isnull=True)
                else:
                    users = users.filter(store_id=store_filter)
        else:
            users = User.all_objects.filter(store__isnull=True).select_related("store").prefetch_related(owned_stores_prefetch).order_by("-date_joined")
        
    q = request.GET.get('q', '').strip()
    status = request.GET.get('status', '')

    if q:
        users = users.filter(Q(email__icontains=q) | Q(first_name__icontains=q) | Q(last_name__icontains=q) | Q(phone__icontains=q))
    if status:
        users = users.filter(status=status)

    if request.GET.get("export") == "excel":
        columns = [
            ("الاسم", lambda u: u.get_full_name()),
            ("البريد الإلكتروني", lambda u: u.email),
            ("الهاتف", lambda u: u.phone),
            ("المتجر التابع له", lambda u: u.store.name if u.store else ("مالك متجر" if u.owned_stores.exists() else "رقميات (المنصة الرئيسية)")),
            ("الفئة", lambda u: u.get_tier_display()),
            ("الحالة", lambda u: u.get_status_display()),
            ("الرصيد المتاح", lambda u: u.wallet.available_balance if hasattr(u, "wallet") and u.wallet else Decimal("0.00")),
            ("الديون", lambda u: u.wallet.debt_balance if hasattr(u, "wallet") and u.wallet else Decimal("0.00")),
            ("تاريخ الانضمام", lambda u: u.date_joined.strftime("%Y-%m-%d")),
        ]
        return export_to_excel(users, "Users", columns)

    return render(request, "site/control_users_list.html", {
        "users": users,
        "query": q,
        "current_status": status,
        "tiers": User.Tier.choices,
        "all_stores": all_stores,
        "all_stores_list": all_stores_list,
        "selected_store_id": store_filter,
    })

@support_required
def control_product_toggle_featured(request, pk):
    product = get_object_or_404(Product, pk=pk)
    product.is_featured = not product.is_featured
    product.save(update_fields=['is_featured'])
    return JsonResponse({"status": "success", "is_featured": product.is_featured})

@support_required
def control_product_reorder_ajax(request, pk):
    product = get_object_or_404(Product, pk=pk)
    direction = request.GET.get('direction')
    
    # Normalize sort orders
    all_products = list(Product.objects.all().order_by('sort_order', 'id'))
    for i, p in enumerate(all_products):
        if p.sort_order != i:
            p.sort_order = i
            p.save(update_fields=['sort_order'])
    
    product.refresh_from_db()
    
    if direction == 'up':
        other = Product.objects.filter(sort_order__lt=product.sort_order).order_by('-sort_order').first()
    elif direction == 'down':
        other = Product.objects.filter(sort_order__gt=product.sort_order).order_by('sort_order').first()
    else:
        return JsonResponse({"status": "error", "message": "Invalid direction"})
    
    if other:
        p_order = product.sort_order
        o_order = other.sort_order
        product.sort_order = o_order
        other.sort_order = p_order
        product.save(update_fields=['sort_order'])
        other.save(update_fields=['sort_order'])
        return JsonResponse({"status": "success", "new_order": product.sort_order})
    
    return JsonResponse({"status": "error", "message": "Cannot move further"})


@support_required
def control_products_reorder_bulk_ajax(request):
    if request.method == "POST":
        import json
        try:
            data = json.loads(request.body)
            product_ids = data.get('product_ids', [])
            for index, p_id in enumerate(product_ids):
                Product.objects.filter(pk=p_id).update(sort_order=index)
            return JsonResponse({"status": "success"})
        except Exception as e:
            return JsonResponse({"status": "error", "message": str(e)}, status=400)
    return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

@support_required
def control_product_import_template(request):
    """
    Generate and download an official Excel template for bulk product import.
    Includes:
    - Products sheet with styled headers (required columns highlighted),
      validations, and 2 real examples (Digital Product & Physical Product).
    - Instructions sheet explaining physical vs digital products, mandatory fields,
      multi-variant products, etc.
    """
    import openpyxl
    from openpyxl.styles import Font, Alignment, PatternFill, Border, Side
    from openpyxl.utils import get_column_letter
    from io import BytesIO
    from django.http import HttpResponse

    wb = openpyxl.Workbook()

    # ── Sheet 1: Products Import Template ──
    ws = wb.active
    ws.title = "قالب استيراد المنتجات"
    ws.sheet_view.rightToLeft = True

    font_header_req = Font(name="Segoe UI", size=11, bold=True, color="FFFFFF")
    font_header_opt = Font(name="Segoe UI", size=11, bold=True, color="FFFFFF")
    font_data = Font(name="Segoe UI", size=10)
    font_example = Font(name="Segoe UI", size=10, italic=True)

    fill_req = PatternFill(start_color="0891b2", end_color="0891b2", fill_type="solid")  # Cyan-600
    fill_opt = PatternFill(start_color="334155", end_color="334155", fill_type="solid")  # Slate-700
    fill_example_digital = PatternFill(start_color="ecfeff", end_color="ecfeff", fill_type="solid")  # Cyan-50
    fill_example_physical = PatternFill(start_color="f0fdf4", end_color="f0fdf4", fill_type="solid")  # Green-50

    align_center = Alignment(horizontal="center", vertical="center", wrap_text=True)
    align_right = Alignment(horizontal="right", vertical="center", wrap_text=True)

    thin_border = Border(
        left=Side(style='thin', color='cbd5e1'),
        right=Side(style='thin', color='cbd5e1'),
        top=Side(style='thin', color='cbd5e1'),
        bottom=Side(style='thin', color='cbd5e1')
    )

    headers = [
        ("معرّف المنتج (ID)", False),
        ("اسم المنتج *", True),
        ("نوع المنتج * (رقمي / مادي)", True),
        ("القسم / التصنيف *", True),
        ("اسم الباقة / الخيار", False),
        ("السعر (سعر البيع) *", True),
        ("التكلفة", False),
        ("سعر الجملة", False),
        ("سعر VIP", False),
        ("الكمية المتوفرة", False),
        ("رمز التخزين (SKU)", False),
        ("نشط (نعم / لا)", False),
        ("طريقة التسليم (يدوي / تلقائي)", False),
        ("الوصف", False),
        ("تعليمات الاستخدام", False),
    ]

    ws.row_dimensions[1].height = 42
    for col_idx, (title, is_req) in enumerate(headers, 1):
        cell = ws.cell(row=1, column=col_idx, value=title)
        cell.font = font_header_req if is_req else font_header_opt
        cell.fill = fill_req if is_req else fill_opt
        cell.alignment = align_center
        cell.border = thin_border

    # Sample rows (Digital & Physical)
    example_digital = [
        "",  # ID empty for new product
        "بطاقة بلايستيشن 50$ (PlayStation Store US)",
        "رقمي",
        "بطاقات رقمية",
        "رصيد 50 دولار أمريكي",
        50.00,
        47.50,
        48.50,
        48.00,
        100,
        "PSN-50-US",
        "نعم",
        "تلقائي",
        "بطاقة شحن رصيد رسمي لمتجر بلايستيشن الأمريكي",
        "يتم تسليم كود التفعيل فوراً بعد الدفع وتظهر في صفحة الطلب",
    ]

    example_physical = [
        "",  # ID empty for new product
        "سماعة ألعاب محيطية RGB (Gaming Headset Pro)",
        "مادي",
        "إكسسوارات وأجهزة",
        "اللون الأسود الملكي",
        35.00,
        22.00,
        28.00,
        26.00,
        50,
        "HDST-RGB-BLK",
        "نعم",
        "يدوي",
        "سماعة ألعاب سلكية بصوت محيطي 7.1 مع مايك عازل للضوضاء وإضاءة RGB",
        "يتم الشحن والتوصيل خلال 24-48 ساعة إلى عنوان العميل",
    ]

    for row_idx, (data_row, fill_color) in enumerate([(example_digital, fill_example_digital), (example_physical, fill_example_physical)], 2):
        ws.row_dimensions[row_idx].height = 30
        for col_idx, val in enumerate(data_row, 1):
            cell = ws.cell(row=row_idx, column=col_idx, value=val)
            cell.font = font_example
            cell.fill = fill_color
            cell.border = thin_border
            cell.alignment = align_right if isinstance(val, str) else align_center

    for col in ws.columns:
        max_len = 0
        col_letter = get_column_letter(col[0].column)
        for cell in col:
            val_str = str(cell.value or "")
            if len(val_str) > max_len:
                max_len = len(val_str)
        ws.column_dimensions[col_letter].width = max(max_len + 4, 15)

    # ── Sheet 2: Instructions ──
    ws2 = wb.create_sheet(title="تعليمات الاستيراد الهامة")
    ws2.sheet_view.rightToLeft = True

    title_cell = ws2.cell(row=1, column=1, value="دليل وتعليمات استيراد المنتجات إلى الكتالوج")
    title_cell.font = Font(name="Segoe UI", size=14, bold=True, color="0891b2")
    ws2.row_dimensions[1].height = 35

    instructions = [
        ("نوع المنتج (مادي أو رقمي)", "• 'رقمي' (Digital): مخصص للمنتجات الرقمية مثل: البطاقات، الأكواد، الشحن المباشر، والاشتراكات.\n• 'مادي' (Physical): للمنتجات الملموسة التي تتطلب شحناً وتوصيلاً وإدارة مخزون كميات (مثل الأجهزة، الإلكترونيات، الإكسسوارات)."),
        ("الحقول الإجبارية (*)", "• اسم المنتج (*)\n• نوع المنتج (*) [اكتب: رقمي أو مادي]\n• القسم / التصنيف (*) [إن لم يكن موجوداً سيتم إنشاؤه تلقائياً في متجرك]\n• السعر (*) [سعر البيع للزبون بالعملة المعتمدة]"),
        ("معرّف المنتج (ID)", "• اتركه فارغاً تماماً عند إضافة منتجات جديدة لأول مرة.\n• ضع معرف المنتج (UUID) فقط في حال رغبتك بتحديث بيانات أو أسعار منتج موجود مسبقاً."),
        ("تعدد الباقات للمنتج الواحد", "• إذا كان لديك منتج يحتوي على أكثر من خيار أو باقة (مثل بطاقة 10$ وبطاقة 50$)، كرر اسم المنتج في سطر جديد مع وضع اسم الباقة والسعر المختلف، وسيقوم النظام بدمج الباقات تلقائياً تحت نفس المنتج!"),
        ("طريقة التسليم", "• 'تلقائي': يتم تسليم أكواد فورية من مخزن المفاتيح بمجرد الدفع.\n• 'يدوي': يتطلب موافقة أو شحن وتنفيذ من التاجر (وهو الخيار الافتراضي للمنتج المادي)."),
        ("الحفظ والرفع", "• قم بتعبئة بيانات منتجاتك ثم احفظ الملف بصيغة Excel (.xlsx).\n• توجه إلى لوحة التحكم -> المنتجات -> زر 'استيراد'، وارفع الملف لتبدأ عملية الإدخال فوراً!"),
    ]

    header_inst_font = Font(name="Segoe UI", size=11, bold=True, color="FFFFFF")
    header_inst_fill = PatternFill(start_color="1e293b", end_color="1e293b", fill_type="solid")

    ws2.cell(row=3, column=1, value="العنصر").fill = header_inst_fill
    ws2.cell(row=3, column=1).font = header_inst_font
    ws2.cell(row=3, column=1).alignment = align_center

    ws2.cell(row=3, column=2, value="التوضيح والشرح").fill = header_inst_fill
    ws2.cell(row=3, column=2).font = header_inst_font
    ws2.cell(row=3, column=2).alignment = align_center
    ws2.row_dimensions[3].height = 25

    for idx, (topic, text) in enumerate(instructions, 4):
        c1 = ws2.cell(row=idx, column=1, value=topic)
        c2 = ws2.cell(row=idx, column=2, value=text)
        c1.font = Font(name="Segoe UI", size=10, bold=True)
        c2.font = font_data
        c1.alignment = Alignment(horizontal="right", vertical="top")
        c2.alignment = Alignment(horizontal="right", vertical="top", wrap_text=True)
        c1.border = thin_border
        c2.border = thin_border
        ws2.row_dimensions[idx].height = 45

    ws2.column_dimensions["A"].width = 28
    ws2.column_dimensions["B"].width = 85

    buf = BytesIO()
    wb.save(buf)
    buf.seek(0)

    response = HttpResponse(
        buf.getvalue(),
        content_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    )
    response["Content-Disposition"] = 'attachment; filename="product_import_template.xlsx"'
    return response


@support_required
def control_product_import(request):
    if request.method == "GET":
        if request.GET.get("template") or request.GET.get("download_template"):
            return control_product_import_template(request)
        return redirect("control_products_list")

    if request.method == "POST" and request.FILES.get("file"):
        import openpyxl
        import uuid
        import re
        from decimal import Decimal

        excel_file = request.FILES["file"]
        default_type_param = request.POST.get("default_product_type", "digital").strip().lower()
        if "physic" in default_type_param or "ماد" in default_type_param:
            fallback_type = "physical"
        else:
            fallback_type = "digital"

        store = getattr(request, "store", None)

        def clean_decimal(v, default="0.00"):
            if v is None:
                return Decimal(default)
            s = str(v).strip()
            if not s:
                return Decimal(default)
            s = re.sub(r'[^\d\.\-]', '', s)
            try:
                return Decimal(s)
            except Exception:
                return Decimal(default)

        try:
            wb = openpyxl.load_workbook(excel_file, data_only=True)
            ws = wb.active

            rows = list(ws.iter_rows(values_only=True))
            if not rows or len(rows) < 2:
                messages.error(request, "الملف فارغ أو لا يحتوي على صفوف بيانات للاستيراد.")
                return redirect("control_products_list")

            # Map headers
            headers = [str(c or "").strip().lower() for c in rows[0]]
            col_map = {}
            for idx, h in enumerate(headers):
                if any(k in h for k in ("معرف", "معرّف", "id", "كود المنتج", "product_id")) and "sku" not in h:
                    col_map["id"] = idx
                elif any(k in h for k in ("نوع المنتج", "النوع", "product_type", "type", "مادي", "رقمي")):
                    col_map["product_type"] = idx
                elif any(k in h for k in ("اسم المنتج", "اسم_المنتج", "المنتج", "name", "title")) and "نوع" not in h:
                    col_map["name"] = idx
                elif any(k in h for k in ("قسم", "تصنيف", "category", "cat", "الفئة")):
                    col_map["category"] = idx
                elif any(k in h for k in ("اسم الباقة", "اسم_الباقة", "باقة", "خيار", "variant", "package")) and "منتج" not in h:
                    col_map["variant_name"] = idx
                elif any(k in h for k in ("سعر البيع", "السعر الأساسي", "السعر", "price", "sale_price")) and not any(x in h for x in ("تكلفة", "جملة", "vip")):
                    col_map["price"] = idx
                elif any(k in h for k in ("تكلفة", "التكلفة", "cost")):
                    col_map["cost"] = idx
                elif any(k in h for k in ("جملة", "الجملة", "wholesale")):
                    col_map["wholesale_price"] = idx
                elif any(k in h for k in ("vip", "سعر vip")):
                    col_map["vip_price"] = idx
                elif any(k in h for k in ("كمية", "كميه", "مخزون", "الكمية", "qty", "quantity", "stock")):
                    col_map["quantity"] = idx
                elif any(k in h for k in ("sku", "رمز التخزين", "كود التخزين", "تخزين")):
                    col_map["sku"] = idx
                elif any(k in h for k in ("نشط", "مفعل", "الحالة", "active", "is_active")):
                    col_map["is_active"] = idx
                elif any(k in h for k in ("تسليم", "طريقة التسليم", "delivery")):
                    col_map["delivery_type"] = idx
                elif any(k in h for k in ("وصف", "الوصف", "description")):
                    col_map["description"] = idx
                elif any(k in h for k in ("تعليمات", "instructions", "ملاحظات")):
                    col_map["instructions"] = idx

            # Fallbacks
            if "name" not in col_map:
                col_map["name"] = 1 if len(headers) > 1 else 0
            if "product_type" not in col_map:
                col_map["product_type"] = 2 if len(headers) > 2 else None
            if "category" not in col_map:
                col_map["category"] = 3 if len(headers) > 3 else (2 if len(headers) > 2 else None)
            if "price" not in col_map:
                col_map["price"] = 5 if len(headers) > 5 else None

            created_prods, updated_prods = 0, 0
            created_vars, updated_vars = 0, 0
            skipped_rows = 0

            for row_idx, row in enumerate(rows[1:], start=2):
                if not any(row):
                    continue

                def get_val(key):
                    if key in col_map and col_map[key] is not None and col_map[key] < len(row):
                        v = row[col_map[key]]
                        return v if v is not None else ""
                    return ""

                name = str(get_val("name")).strip()
                if not name:
                    skipped_rows += 1
                    continue

                # Determine Product Type (Physical vs Digital)
                raw_type = str(get_val("product_type")).strip().lower()
                if not raw_type:
                    prod_type = fallback_type
                elif any(k in raw_type for k in ("ماد", "physic")):
                    prod_type = "physical"
                elif any(k in raw_type for k in ("رقم", "digit")):
                    prod_type = "digital"
                else:
                    prod_type = fallback_type

                # Category
                cat_name = str(get_val("category")).strip() or "عام"
                if store:
                    category = Category.objects.filter(name=cat_name, store=store).first()
                    if not category:
                        category = Category.objects.create(name=cat_name, store=store, is_active=True)
                else:
                    category = Category.objects.filter(name=cat_name, store__isnull=True).first()
                    if not category:
                        category = Category.objects.create(name=cat_name, store=None, is_active=True)

                # Active status
                raw_active = str(get_val("is_active")).strip().lower()
                if raw_active:
                    is_active = raw_active in ("نعم", "yes", "true", "1", "نشط", "مفعل")
                else:
                    is_active = True

                # Quantities & Inventory
                qty_raw = get_val("quantity")
                try:
                    qty = int(clean_decimal(qty_raw, "0"))
                except Exception:
                    qty = 0

                desc = str(get_val("description")).strip()
                instr = str(get_val("instructions")).strip()

                # Product Lookup / Upsert
                raw_id = str(get_val("id")).strip()
                product = None
                if raw_id:
                    try:
                        if store:
                            product = Product.all_objects.filter(id=raw_id, store=store).first()
                        else:
                            product = Product.all_objects.filter(id=raw_id).first()
                    except Exception:
                        product = None

                if not product:
                    if store:
                        product = Product.all_objects.filter(name=name, store=store).first()
                    else:
                        product = Product.all_objects.filter(name=name, store__isnull=True).first()

                if product:
                    product.name = name
                    product.product_type = prod_type
                    product.category = category
                    product.is_active = is_active
                    if desc:
                        product.description = desc
                    if instr:
                        product.instructions = instr
                    if prod_type == "physical":
                        product.track_inventory = True
                        if qty > 0:
                            product.quantity = qty
                            product.is_out_of_stock = False
                    product.save()
                    updated_prods += 1
                else:
                    product = Product.objects.create(
                        store=store,
                        name=name,
                        product_type=prod_type,
                        category=category,
                        is_active=is_active,
                        description=desc,
                        instructions=instr,
                        track_inventory=(prod_type == "physical"),
                        quantity=qty if (prod_type == "physical" and qty > 0) else 0,
                        is_out_of_stock=False,
                    )
                    created_prods += 1

                # Variant Upsert
                variant_name = str(get_val("variant_name")).strip() or name
                price = clean_decimal(get_val("price"), "0.00")
                cost = clean_decimal(get_val("cost"), "0.00")
                wholesale_price = clean_decimal(get_val("wholesale_price"), "0.00")
                vip_price = clean_decimal(get_val("vip_price"), "0.00")

                # Delivery Type
                raw_delivery = str(get_val("delivery_type")).strip().lower()
                if any(k in raw_delivery for k in ("تلقائ", "auto", "key", "كود")):
                    delivery_type = "keys"
                else:
                    delivery_type = "manual"

                sku_val = str(get_val("sku")).strip()
                variant = None
                if sku_val:
                    variant = ProductVariant.all_objects.filter(sku=sku_val).first()

                if not variant:
                    variant = ProductVariant.all_objects.filter(product=product, name=variant_name).first()

                if variant:
                    variant.price = price
                    if cost > 0:
                        variant.cost = cost
                    if wholesale_price > 0:
                        variant.wholesale_price = wholesale_price
                    if vip_price > 0:
                        variant.vip_price = vip_price
                    variant.delivery_type = delivery_type
                    variant.is_active = is_active
                    variant.save()
                    updated_vars += 1
                else:
                    if not sku_val or ProductVariant.all_objects.filter(sku=sku_val).exists():
                        sku_val = f"SKU-{str(product.id)[:6].upper()}-{uuid.uuid4().hex[:4].upper()}"

                    ProductVariant.objects.create(
                        product=product,
                        name=variant_name,
                        sku=sku_val,
                        price=price,
                        cost=cost,
                        wholesale_price=wholesale_price,
                        vip_price=vip_price,
                        delivery_type=delivery_type,
                        is_active=is_active,
                    )
                    created_vars += 1

            messages.success(
                request,
                f"تم اكتمال الاستيراد بنجاح! تم إنشاء {created_prods} منتج جديد، وتحديث {updated_prods} منتج قائم، ومعالجة {created_vars + updated_vars} باقة بنجاح."
            )
        except Exception as e:
            logger.exception("Product Excel Import Error: %s", e)
            messages.error(request, f"حدث خطأ أثناء قراءة ومعالجة ملف الاستيراد: {str(e)}")

    return redirect("control_products_list")

@support_required
def control_categories_list(request):
    store = getattr(request, "store", None)
    if store:
        categories = Category.all_objects.filter(store=store).order_by('sort_order', 'name')
    else:
        categories = Category.all_objects.filter(store__isnull=True).order_by('sort_order', 'name')
    return render(request, "site/control_categories_list.html", {"categories": categories})

@support_required
def control_category_quick_rename_ajax(request, pk):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "طريقة غير مدعومة"}, status=405)
    category = get_object_or_404(Category, pk=pk)
    new_name = request.POST.get("name", "").strip()
    if not new_name and request.body:
        try:
            import json as _json
            body = _json.loads(request.body.decode("utf-8"))
            new_name = body.get("name", "").strip()
        except Exception:
            pass
    if not new_name:
        return JsonResponse({"status": "error", "message": "الاسم لا يمكن أن يكون فارغاً"}, status=400)
    category.name = new_name
    category.save(update_fields=["name"])
    return JsonResponse({"status": "success", "name": category.name})

@support_required
def control_category_quick_image_ajax(request, pk):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "طريقة غير مدعومة"}, status=405)
    category = get_object_or_404(Category, pk=pk)
    image_file = request.FILES.get("image")
    if not image_file:
        return JsonResponse({"status": "error", "message": "لم يتم تحديد صورة"}, status=400)
    category.image = image_file
    category.save(update_fields=["image"])
    return JsonResponse({"status": "success", "image_url": category.image.url})

@support_required
def control_categories_reorder_bulk_ajax(request):
    if request.method != "POST":
        return JsonResponse({"status": "error"}, status=405)
    import json as _json
    try:
        data = _json.loads(request.body)
        cat_ids = data.get("category_ids", [])
        for idx, cat_id in enumerate(cat_ids):
            Category.objects.filter(pk=cat_id).update(sort_order=idx)
        return JsonResponse({"status": "success"})
    except Exception as e:
        return JsonResponse({"status": "error", "message": str(e)}, status=400)

@support_required
def control_category_reorder_ajax(request, pk):
    category = get_object_or_404(Category, pk=pk)
    direction = request.GET.get('direction', 'up')
    cat_list = list(Category.objects.all().order_by('sort_order', 'id'))
    try:
        idx = cat_list.index(category)
        if direction == 'up' and idx > 0:
            swap = cat_list[idx - 1]
            category.sort_order, swap.sort_order = swap.sort_order, category.sort_order
            if category.sort_order == swap.sort_order:
                swap.sort_order += 1
            category.save(update_fields=['sort_order'])
            swap.save(update_fields=['sort_order'])
        elif direction == 'down' and idx < len(cat_list) - 1:
            swap = cat_list[idx + 1]
            category.sort_order, swap.sort_order = swap.sort_order, category.sort_order
            if category.sort_order == swap.sort_order:
                category.sort_order += 1
            category.save(update_fields=['sort_order'])
            swap.save(update_fields=['sort_order'])
        return JsonResponse({"status": "success"})
    except Exception as e:
        return JsonResponse({"status": "error", "message": str(e)}, status=400)

@support_required
def control_category_merge_ajax(request, pk, target_pk):
    """Merge category pk INTO target_pk: move all products then delete pk."""
    if request.method != "POST":
        return JsonResponse({"status": "error"}, status=405)
    source = get_object_or_404(Category, pk=pk)
    target = get_object_or_404(Category, pk=target_pk)
    if source.pk == target.pk:
        return JsonResponse({"status": "error", "message": "لا يمكن دمج قسم مع نفسه"}, status=400)
    try:
        from apps.catalog.models import Product as _Product
        _Product.objects.filter(category=source).update(category=target)
        source_name = source.name
        source.delete()
        return JsonResponse({"status": "success", "message": f"تم نقل منتجات '{source_name}' إلى '{target.name}' وحذف القسم."})
    except Exception as e:
        return JsonResponse({"status": "error", "message": str(e)}, status=400)

@support_required
def control_delete_empty_categories_ajax(request):
    """Delete all categories that have zero products. Safe: only removes empty ones without products."""
    try:
        from django.db.models import Count
        store = getattr(request, "store", None)
        if store:
            qs = Category.all_objects.filter(store=store)
        else:
            qs = Category.all_objects.filter(store__isnull=True)
            if not qs.exists():
                qs = Category.all_objects.all()

        empty_cats = qs.annotate(p_count=Count('products'), c_count=Count('children')).filter(p_count=0, c_count=0)

        if request.method == "GET":
            names = list(empty_cats.values_list("name", flat=True))
            return JsonResponse({
                "status": "preview",
                "empty_count": len(names),
                "empty_names": names[:30]
            })

        if request.method != "POST":
            return JsonResponse({"status": "error", "message": "طريقة غير مدعومة"}, status=405)

        names = list(empty_cats.values_list("name", flat=True))
        count = empty_cats.count()
        if count == 0:
            return JsonResponse({"status": "warning", "deleted_count": 0, "message": "لا توجد أي أقسام فارغة حالياً."})

        empty_cats.delete()
        return JsonResponse({
            "status": "success",
            "deleted_count": count,
            "deleted_names": names,
            "message": f"تم بنجاح حذف {count} قسم فارغ."
        })
    except Exception as e:
        return JsonResponse({"status": "error", "message": str(e)}, status=400)

@support_required
def control_category_edit(request, pk=None):
    category = get_object_or_404(Category, pk=pk) if pk else None
    form = CategoryForm(request.POST or None, request.FILES or None, instance=category)
    if request.method == "POST" and form.is_valid():
        form.save()
        messages.success(request, "تم حفظ التصنيف بنجاح.")
        return redirect("control_categories_list")
    return render(request, "site/control_category_form.html", {"form": form, "category": category})

def _round_decimal_to_step(value, step, mode="nearest"):
    from decimal import Decimal, ROUND_CEILING, ROUND_FLOOR, ROUND_HALF_UP

    val = Decimal(str(value or "0"))
    stp = Decimal(str(step or "0"))
    if stp <= Decimal("0"):
        return val
    if val <= Decimal("0"):
        return Decimal("0.00")

    ratio = val / stp
    nearest_int = ratio.to_integral_value(rounding=ROUND_HALF_UP)
    # Snap tiny division/conversion jitter (e.g. 42.9999998 -> 43) so repeated ceil/floor stays exact
    if abs(ratio - nearest_int) < Decimal("0.0001"):
        mult = nearest_int
    elif mode == "ceil":
        mult = ratio.to_integral_value(rounding=ROUND_CEILING)
    elif mode == "floor":
        mult = ratio.to_integral_value(rounding=ROUND_FLOOR)
    else:
        mult = nearest_int

    rounded = mult * stp
    if rounded <= Decimal("0") and val > Decimal("0"):
        # Protect positive prices from dropping to zero on coarse floor rounding
        return val
    return rounded


def _apply_bulk_price_rounding(variants_qs, round_currency, round_step, round_mode, syp_rate, include_tiers=False, store=None):
    from decimal import Decimal, ROUND_HALF_UP
    from django.core.cache import cache

    curr = (round_currency or "SYP").strip().upper()
    mode = (round_mode or "nearest").strip().lower()
    if mode not in ("nearest", "ceil", "floor"):
        mode = "nearest"
    step = Decimal(str(round_step or "0"))
    if step <= Decimal("0"):
        raise ValueError("قيمة التقريب يجب أن تكون أكبر من صفر.")
    rate = Decimal(str(syp_rate or "0"))
    if curr == "SYP" and rate <= Decimal("0"):
        raise ValueError("سعر صرف الليرة السورية غير مضبوط بشكل صحيح.")

    def _convert_price(usd_val):
        usd_dec = Decimal(str(usd_val or "0"))
        if usd_dec <= Decimal("0"):
            return usd_dec
        if curr == "SYP":
            syp_val = (usd_dec * rate).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)
            rounded_syp = _round_decimal_to_step(syp_val, step, mode)
            return (rounded_syp / rate).quantize(Decimal("0.00000001"), rounding=ROUND_HALF_UP)
        rounded_usd = _round_decimal_to_step(usd_dec, step, mode)
        return rounded_usd.quantize(Decimal("0.00000001"), rounding=ROUND_HALF_UP)

    updated_count = 0
    for variant in variants_qs:
        changed_fields = []
        if variant.price and variant.price > Decimal("0"):
            new_p = _convert_price(variant.price)
            if new_p != variant.price:
                variant.price = new_p
                changed_fields.append("price")
        if include_tiers:
            if variant.wholesale_price and variant.wholesale_price > Decimal("0"):
                new_wp = _convert_price(variant.wholesale_price)
                if new_wp != variant.wholesale_price:
                    variant.wholesale_price = new_wp
                    changed_fields.append("wholesale_price")
            if variant.vip_price and variant.vip_price > Decimal("0"):
                new_vp = _convert_price(variant.vip_price)
                if new_vp != variant.vip_price:
                    variant.vip_price = new_vp
                    changed_fields.append("vip_price")
        if changed_fields:
            variant.save(update_fields=changed_fields)
            updated_count += 1

    try:
        store_id = getattr(store, "id", "global")
        store_key = str(store.id) if store else "main"
        cache.delete(f"home_page_ctx_v5_{store_id}")
        cache.delete(f"home_page_ctx_v2_{store_id}")
        cache.delete(f"api_app_home_feed_v7_{store_key}")
        cache.delete("api_offline_catalog_data")
        cache.clear()
    except Exception:
        pass
    return updated_count


@support_required
def control_products_list(request):
    from django.contrib import messages
    from django.urls import reverse
    from urllib.parse import urlencode
    from decimal import Decimal
    store = getattr(request, "store", None)
    _, syp_buy_rate, _ = _get_app_syp_currency_and_rates(store)
    if request.method == "POST":
        action = request.POST.get("action")
        if action == "bulk_round_prices":
            from apps.catalog.models import ProductVariant
            round_currency = (request.POST.get("round_currency") or "SYP").strip().upper()
            round_mode = (request.POST.get("round_mode") or "nearest").strip().lower()
            step_choice = (request.POST.get("round_step_choice") or "").strip()
            custom_step = (request.POST.get("custom_round_step") or "").strip()
            apply_to = (request.POST.get("apply_to") or "all").strip()
            category_id = (request.POST.get("round_category_id") or "").strip()
            include_tiers = request.POST.get("include_tiers") in ("1", "true", "on", "yes")
            include_api = request.POST.get("include_api", "1") in ("1", "true", "on", "yes")
            product_ids = [x.strip() for x in request.POST.getlist("selected_products") if x.strip()]

            try:
                raw_step = custom_step if (step_choice == "custom" or not step_choice) else step_choice
                step_dec = Decimal(raw_step.replace(",", "."))
                if step_dec <= Decimal("0"):
                    raise ValueError("يرجى إدخال قيمة تقريب صحيحة أكبر من صفر.")

                variants_qs = ProductVariant.objects.filter(
                    product__store=store
                ) if store else ProductVariant.objects.filter(product__store__isnull=True)

                if apply_to == "selected":
                    if not product_ids:
                        messages.error(request, "لم تقم بتحديد أي منتجات لتقريب أسعارها.")
                        return redirect("control_products_list")
                    variants_qs = variants_qs.filter(product_id__in=product_ids)
                elif apply_to == "category":
                    if not category_id:
                        messages.error(request, "يرجى اختيار القسم المطلوب تقريب أسعاره.")
                        return redirect("control_products_list")
                    variants_qs = variants_qs.filter(product__category_id=category_id)

                if not include_api and apply_to != "selected":
                    variants_qs = variants_qs.filter(product__is_api_product=False)

                updated_count = _apply_bulk_price_rounding(
                    variants_qs=variants_qs,
                    round_currency=round_currency,
                    round_step=step_dec,
                    round_mode=round_mode,
                    syp_rate=Decimal(str(syp_buy_rate)),
                    include_tiers=include_tiers,
                    store=store,
                )
                mode_ar = {"nearest": "إلى أقرب", "ceil": "إلى أعلى", "floor": "إلى أخفض"}.get(round_mode, "إلى أقرب")
                curr_ar = "ل.س (SYP)" if round_currency == "SYP" else "دولار ($)"
                step_clean = f"{step_dec.normalize():f}"
                messages.success(
                    request,
                    f"✅ تم تقريب أسعار {updated_count} باقة ({mode_ar} مضاعفات {step_clean} {curr_ar}) وتحديث الكتالوج بنجاح."
                )
            except Exception as e:
                messages.error(request, f"فشل تقريب الأسعار: {str(e)}")

            safe_params = {}
            for k in ("category", "q", "view", "per_page"):
                v = (request.POST.get(f"return_{k}") or "").strip()
                if v:
                    safe_params[k] = v
            target_url = reverse("control_products_list")
            if safe_params:
                target_url = f"{target_url}?{urlencode(safe_params)}"
            return redirect(target_url)

        elif action == "bulk_adjust_prices":
            from decimal import Decimal
            from apps.catalog.models import ProductVariant
            from django.contrib import messages
            
            product_ids = request.POST.getlist("selected_products")
            adjust_type = request.POST.get("adjust_type")
            adjust_value = request.POST.get("adjust_value", "0")
            apply_to = request.POST.get("apply_to", "selected") # "selected" or "all"
            
            try:
                value = Decimal(str(adjust_value))
                if store:
                    variants_qs = ProductVariant.objects.filter(product__store=store, product__is_api_product=False)
                else:
                    variants_qs = ProductVariant.objects.filter(product__is_api_product=False)
                
                if apply_to == "selected" and product_ids:
                    variants_qs = variants_qs.filter(product_id__in=product_ids)
                elif apply_to == "selected" and not product_ids:
                    messages.error(request, "لم تقم بتحديد أي منتجات لتعديل أسعارها.")
                    return redirect("control_products_list")
                
                count = 0
                for variant in variants_qs:
                    price = variant.price
                    if adjust_type == "fixed_increase":
                        price += value
                    elif adjust_type == "fixed_decrease":
                        price -= value
                    elif adjust_type == "percent_increase":
                        price = price * (Decimal("1") + (value / Decimal("100")))
                    elif adjust_type == "percent_decrease":
                        price = price * (Decimal("1") - (value / Decimal("100")))
                    elif adjust_type == "set_fixed":
                        price = value
                    
                    if price < 0:
                        price = Decimal("0.00")
                        
                    variant.price = price.quantize(Decimal("0.01"))
                    variant.save(update_fields=['price'])
                    count += 1
                messages.success(request, f"تم بنجاح تعديل أسعار {count} باقة في المنتجات العادية.")
            except Exception as e:
                messages.error(request, f"فشل التعديل الجماعي: {str(e)}")
            return redirect("control_products_list")

        elif action == "set_unified_products_image":
            import os
            import uuid
            import shutil
            from django.conf import settings
            from django.core.files.storage import default_storage
            from django.core.cache import cache

            apply_to = request.POST.get("apply_to", "all")  # "all", "category", "missing_only", or "selected"
            category_id = request.POST.get("category_id")
            product_ids = request.POST.getlist("selected_products")
            if len(product_ids) == 1 and "," in product_ids[0]:
                product_ids = [x.strip() for x in product_ids[0].split(",") if x.strip()]

            uploaded_image = request.FILES.get("unified_image")
            image_choice = request.POST.get("image_choice", "official")
            use_official_emblem = (image_choice == "official") or (request.POST.get("use_official_emblem") == "1")

            if apply_to == "selected" and product_ids:
                qs = Product.all_objects.filter(id__in=product_ids)
            elif apply_to == "category" and category_id:
                qs = Product.all_objects.filter(category_id=category_id)
                if store:
                    qs = qs.filter(store=store)
            elif apply_to == "missing_only":
                from django.db.models import Q
                qs = Product.all_objects.filter(Q(image__isnull=True) | Q(image=""))
                if store:
                    qs = qs.filter(store=store)
            else:
                if store:
                    qs = Product.all_objects.filter(store=store)
                else:
                    qs = Product.all_objects.all()

            # Ensure default media file physically exists on disk
            target_dir = os.path.join(settings.MEDIA_ROOT, "products", "main")
            target_file = os.path.join(target_dir, "raqamiyat_official_brand_product.jpg")
            try:
                os.makedirs(target_dir, exist_ok=True)
                if not os.path.exists(target_file):
                    src_file = os.path.join(settings.BASE_DIR, "apps", "site", "static", "site", "img", "raqamiyat_logo_square.jpg")
                    if os.path.exists(src_file):
                        shutil.copyfile(src_file, target_file)
            except Exception as e:
                logger.debug(f"Media file creation error: {e}")

            count = 0
            if uploaded_image:
                ext = os.path.splitext(uploaded_image.name)[1].lower() or ".jpg"
                clean_name = f"unified_{uuid.uuid4().hex[:8]}{ext}"
                file_path = default_storage.save(f"products/main/{clean_name}", uploaded_image)
                for prod in qs:
                    prod.image = file_path
                    prod.save(update_fields=["image", "updated_at"])
                    count += 1
                messages.success(request, f"✅ تم بنجاح تعيين الصورة المرفوعة كصورة موحدة لـ {count} منتج.")
            elif use_official_emblem:
                official_rel_path = "products/main/raqamiyat_official_brand_product.jpg"
                for prod in qs:
                    prod.image = official_rel_path
                    prod.save(update_fields=["image", "updated_at"])
                    count += 1
                messages.success(request, f"✅ تم بنجاح تطبيق صورة وهوية رقميات الرسمية الموحدة على {count} منتج.")
            else:
                messages.error(request, "يرجى رفع صورة أو اختيار تطبيق هوية رقميات الموحدة.")

            # Invalidate all storefront caches
            try:
                cache.delete(f"home_page_ctx_v5_{getattr(store, 'id', 'global')}")
                cache.delete(f"home_page_ctx_v2_{getattr(store, 'id', 'global')}")
                cache.clear()
            except Exception:
                pass
            return redirect("control_products_list")

        elif action == "sync_alkasr_catalog":
            from apps.providers.models import ProviderProfile
            from services.provider.alkasr.mapper import AlkasrMapperService
            from apps.common.tenant_utils import bypass_tenant_filter

            try:
                with bypass_tenant_filter():
                    profiles = ProviderProfile.all_objects.filter(is_active=True)
                    if not profiles.exists():
                        messages.warning(request, "لم يتم العثور على ملفات تعريف نشطة للمزود الكاسر VIP.")
                    else:
                        total_created, total_updated = 0, 0
                        for prof in profiles:
                            mapper = AlkasrMapperService(prof)
                            stats = mapper.map_all_to_catalog()
                            total_created += stats.get("root_products_created", 0) + stats.get("variants_created", 0)
                            total_updated += stats.get("root_products_updated", 0) + stats.get("variants_updated", 0)
                        messages.success(
                            request,
                            f"تمت مزامنة واستيراد خدمات الكاسر VIP بنجاح عبر الأقسام العشرة! (تم إنشاء {total_created} عنصر وتحديث {total_updated} عنصر)."
                        )
            except Exception as e:
                logger.exception("Error syncing Alkasr catalog from control: %s", e)
                messages.error(request, f"حدث خطأ أثناء مزامنة الكتالوج من الكاسر: {str(e)}")
            return redirect("control_products_list")

        elif action == "import_raqamiyat_for_store" and store:
            from apps.stores.services import import_raqamiyat_products_for_store
            try:
                stats = import_raqamiyat_products_for_store(store)
                messages.success(
                    request,
                    f"تمت مزامنة واستيراد منتجات رقميات بنجاح إلى متجرك! "
                    f"(الأقسام: {stats['categories_created']} جديد / {stats['categories_updated']} محدث، "
                    f"المنتجات: {stats['products_created']} جديد / {stats['products_updated']} محدث، "
                    f"الباقات: {stats['variants_created']} جديد / {stats['variants_updated']} محدث)."
                )
            except Exception as e:
                logger.exception("Error importing Raqamiyat products for store: %s", e)
                messages.error(request, f"حدث خطأ أثناء استيراد المنتجات: {str(e)}")
            return redirect("control_products_list")

    if store:
        products = Product.all_objects.filter(store=store)
        base_cat_qs = Category.all_objects.filter(store=store)
    else:
        products = Product.all_objects.filter(store__isnull=True)
        base_cat_qs = Category.all_objects.filter(store__isnull=True)

    base_prod_qs = products
    products = products.select_related('category').prefetch_related('variants').order_by('sort_order', 'name')
    cat_id = request.GET.get('category')
    if cat_id:
        cat_id_clean = str(cat_id).strip().lower()
        if cat_id_clean in ("all", "none", "null", "undefined", ""):
            cat_id = None
        else:
            import uuid
            try:
                uuid.UUID(str(cat_id).strip())
            except (ValueError, TypeError):
                cat_id = None
    active_category = None
    if cat_id:
        active_category = base_cat_qs.filter(id=cat_id).first()
        if active_category:
            products = products.filter(category_id=cat_id)

    q = request.GET.get('q', '').strip()
    view_mode = request.GET.get('view', 'list')

    if q:
        if q.lower() != "all":
            q_filter = (
                Q(name__icontains=q) |
                Q(category__name__icontains=q) |
                Q(id__icontains=q) |
                Q(variants__sku__icontains=q) |
                Q(variants__name__icontains=q)
            )
            for w in q.split():
                if len(w) > 1:
                    q_filter |= Q(name__icontains=w) | Q(variants__name__icontains=w)
            products = products.filter(q_filter).distinct()

    if request.GET.get("export") == "excel":
        from decimal import Decimal
        columns = [
            ("معرّف المنتج (ID)", lambda p: str(p.id)),
            ("اسم المنتج *", lambda p: p.name),
            ("نوع المنتج * (رقمي / مادي)", lambda p: "مادي" if p.product_type == "physical" else "رقمي"),
            ("القسم / التصنيف *", lambda p: p.category.name if p.category else ""),
            ("اسم الباقة / الخيار", lambda p: p.variants.first().name if p.variants.exists() else p.name),
            ("السعر (سعر البيع) *", lambda p: p.variants.first().price if p.variants.exists() else Decimal("0.00")),
            ("التكلفة", lambda p: p.variants.first().cost if p.variants.exists() else Decimal("0.00")),
            ("سعر الجملة", lambda p: p.variants.first().wholesale_price if p.variants.exists() else Decimal("0.00")),
            ("سعر VIP", lambda p: p.variants.first().vip_price if p.variants.exists() else Decimal("0.00")),
            ("الكمية المتوفرة", lambda p: p.quantity if p.product_type == "physical" else 0),
            ("رمز التخزين (SKU)", lambda p: p.variants.first().sku if p.variants.exists() else ""),
            ("نشط (نعم / لا)", lambda p: "نعم" if p.is_active else "لا"),
            ("طريقة التسليم (يدوي / تلقائي)", lambda p: "تلقائي" if (p.variants.exists() and p.variants.first().delivery_type == "keys") else "يدوي"),
            ("الوصف", lambda p: p.description or ""),
        ]
        return export_to_excel(products, "Products", columns)

    # Per-page selector support (10, 25, 50, 100, or all)
    per_page_param = request.GET.get('per_page', '25')
    if per_page_param == 'all':
        per_page = 10000
    else:
        try:
            per_page = int(per_page_param)
            if per_page not in [10, 25, 50, 100]:
                per_page = 25
        except (ValueError, TypeError):
            per_page = 25

    from django.core.paginator import Paginator
    paginator = Paginator(products, per_page)
    page_number = request.GET.get('page')
    page_obj = paginator.get_page(page_number)

    show_all_cats = request.GET.get('all_cats') == '1'
    from django.db.models import Count
    categories_qs = base_cat_qs.filter(is_active=True).annotate(
        product_count=Count('products')
    )
    if not show_all_cats:
        categories = list(categories_qs.filter(product_count__gt=0).order_by('sort_order', 'name'))
        if not categories:
            categories = list(categories_qs.order_by('sort_order', 'name'))
    else:
        categories = list(categories_qs.order_by('sort_order', 'name'))

    all_categories = list(base_cat_qs.order_by('sort_order', 'name'))
    all_products = list(base_prod_qs.order_by('name').values('id', 'name', 'category__name'))

    return render(request, "site/control_products_list.html", {
        "products": page_obj,
        "all_products": all_products,
        "query": q,
        "view_mode": view_mode,
        "active_category": active_category,
        "categories": categories,
        "all_categories": all_categories,
        "show_all_cats": show_all_cats,
        "per_page": per_page_param,
        "syp_rate": syp_buy_rate,
    })

@support_required
def control_product_quick_image_ajax(request, pk):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "طريقة الطلب غير صحيحة."}, status=405)
    
    product = get_object_or_404(Product, pk=pk)
    image_file = request.FILES.get("image")
    if not image_file:
        return JsonResponse({"status": "error", "message": "لم يتم تحديد أي ملف صورة."}, status=400)

    studio_enhance = request.POST.get("studio_enhance", "true").lower() in ("true", "1", "yes")
    if studio_enhance:
        try:
            from apps.catalog.studio_camera import process_camera_product_snapshot
            from django.core.files.base import ContentFile
            from django.utils.text import slugify
            raw_bytes = image_file.read()
            processed_bytes = process_camera_product_snapshot(
                raw_bytes,
                isolate_white=True,
                add_hallmark=True,
                target_size=800,
                bg_style="studio_white",
                auto_straighten=True,
                filter_mode="auto_hdr",
            )
            filename = f"{slugify(product.name) or 'product'}_{str(product.id)[:8]}_studio.jpg"
            product.image.save(filename, ContentFile(processed_bytes), save=True)
        except Exception as exc:
            logger.warning("Quick image AI studio fallback for %s: %s", pk, exc)
            image_file.seek(0)
            product.image = image_file
            product.save(update_fields=["image"])
    else:
        product.image = image_file
        product.save(update_fields=["image"])

    try:
        from django.core.cache import cache
        cache.delete("api_offline_catalog_data")
    except Exception:
        pass

    return JsonResponse({
        "status": "success",
        "message": "تمت معالجة وتحديث صورة المنتج بالذكاء الاصطناعي بنجاح.",
        "image_url": product.image.url
    })

@support_required
def control_product_quick_rename_ajax(request, pk):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "طريقة الطلب غير صحيحة."}, status=405)
    
    import json
    product = get_object_or_404(Product, pk=pk)
    
    new_name = request.POST.get("name", "").strip()
    if not new_name and request.body:
        try:
            body = json.loads(request.body.decode("utf-8"))
            new_name = body.get("name", "").strip()
        except Exception:
            pass
            
    if not new_name:
        return JsonResponse({"status": "error", "message": "الاسم لا يمكن أن يكون فارغاً."}, status=400)
        
    product.name = new_name
    product.save(update_fields=["name"])
    
    return JsonResponse({
        "status": "success",
        "message": "تم تعديل اسم المنتج بنجاح.",
        "name": product.name
    })

@support_required
def control_product_change_category_ajax(request, pk=None):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "طريقة الطلب غير صحيحة."}, status=405)
    if not pk:
        pk = request.POST.get("product_id")
        if not pk and request.body:
            try:
                import json as _json
                data = _json.loads(request.body.decode("utf-8"))
                pk = data.get("product_id")
            except Exception:
                pass
    if not pk:
        return JsonResponse({"status": "error", "message": "لم يتم تحديد المنتج."}, status=400)
    product = get_object_or_404(Product, pk=pk)
    cat_id = request.POST.get("category_id")
    if not cat_id and request.body:
        try:
            import json as _json
            data = _json.loads(request.body.decode("utf-8"))
            cat_id = data.get("category_id")
        except Exception:
            pass
    if not cat_id:
        return JsonResponse({"status": "error", "message": "لم يتم تحديد القسم الجديد."}, status=400)
    category = get_object_or_404(Category, pk=cat_id)
    product.category = category
    product.save(update_fields=["category"])
    return JsonResponse({
        "status": "success",
        "category_id": str(category.id),
        "category_name": category.name,
        "message": f"تم نقل المنتج '{product.name}' إلى قسم '{category.name}' بنجاح."
    })


@support_required
def control_variant_transfer_ajax(request):
    """
    Transfers a ProductVariant from one Product to another.
    GET: returns JSON list of variants for a given product_id.
    POST: transfers variant_id to target_product_id.
    """
    from apps.catalog.models import ProductVariant, Product

    if request.method == "GET":
        product_id = request.GET.get("product_id")
        if not product_id:
            return JsonResponse({"status": "error", "message": "لم يتم تحديد المنتج."}, status=400)
        store = getattr(request, "store", None)
        qs = ProductVariant.objects.filter(product_id=product_id)
        if store:
            qs = qs.filter(product__store=store)
        variants = [{"id": str(v.id), "name": v.name, "price": str(v.price)} for v in qs]
        return JsonResponse({"status": "success", "variants": variants})

    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "طريقة الطلب غير صحيحة."}, status=405)

    import json as _json
    variant_id = request.POST.get("variant_id")
    target_product_id = request.POST.get("target_product_id")

    if (not variant_id or not target_product_id) and request.body:
        try:
            data = _json.loads(request.body.decode("utf-8"))
            variant_id = variant_id or data.get("variant_id")
            target_product_id = target_product_id or data.get("target_product_id")
        except Exception:
            pass

    if not variant_id:
        return JsonResponse({"status": "error", "message": "يرجى اختيار الباقة المراد نقلها."}, status=400)
    if not target_product_id:
        return JsonResponse({"status": "error", "message": "يرجى اختيار المنتج الهدف المراد نقل الباقة إليه."}, status=400)

    store = getattr(request, "store", None)
    try:
        if store:
            variant = ProductVariant.objects.get(pk=variant_id, product__store=store)
            target_product = Product.objects.get(pk=target_product_id, store=store)
        else:
            variant = ProductVariant.all_objects.get(pk=variant_id)
            target_product = Product.all_objects.get(pk=target_product_id)
    except ProductVariant.DoesNotExist:
        return JsonResponse({"status": "error", "message": "الباقة غير موجودة أو ليس لديك صلاحية الوصول إليها."}, status=404)
    except Product.DoesNotExist:
        return JsonResponse({"status": "error", "message": "المنتج الهدف غير موجود."}, status=404)

    old_product = variant.product
    if str(old_product.id) == str(target_product.id):
        return JsonResponse({"status": "error", "message": "الباقة تتبع بالفعل لهذا المنتج."}, status=400)

    # Move variant
    variant.product = target_product
    variant.save(update_fields=["product"])

    return JsonResponse({
        "status": "success",
        "message": f"تم نقل باقة '{variant.name}' من منتج '{old_product.name}' إلى منتج '{target_product.name}' بنجاح.",
        "variant_id": str(variant.id),
        "old_product_id": str(old_product.id),
        "target_product_id": str(target_product.id),
        "target_product_name": target_product.name
    })




@support_required
def control_orders_list(request):
    store = getattr(request, "store", None)
    if store:
        base_qs = Order.all_objects.filter(store=store)
    else:
        base_qs = Order.all_objects.filter(store__isnull=True)
    
    # Explicit manual sync trigger via button ?sync=1
    if request.GET.get("sync") == "1":
        try:
            from apps.orders.sync_service import sync_pending_orders_batch
            res = sync_pending_orders_batch(limit=30)
            if res.get("updated", 0) > 0:
                messages.success(request, f"تم فحص وتحديث حالة {res['updated']} طلب بنجاح من المزود.")
            else:
                messages.info(request, "تم فحص حالات الطلبات مع المزود وجميع الحالات محدثة.")
        except Exception as exc:
            messages.warning(request, f"تعذر استكمال المزامنة الفورية: {exc}")

    # Auto-sync active pending/processing orders on view load (top 10)
    else:
        active_pending = base_qs.filter(
            status__in=[Order.Status.PROCESSING, Order.Status.PENDING]
        )[:10]
        if active_pending.exists():
            try:
                from apps.orders.sync_service import sync_pending_orders_batch
                sync_pending_orders_batch(orders_qs=active_pending, limit=10)
            except Exception:
                pass

    total_count = base_qs.count()
    refund_pending_qs = base_qs.filter(
        Q(metadata__refund_status='pending') | Q(metadata__refund_requested=True)
    ).exclude(
        Q(metadata__refund_status__in=['approved', 'rejected']) |
        Q(status__in=[Order.Status.REFUNDED, Order.Status.CANCELLED])
    )
    from apps.payments.models import DepositRequest
    deposit_refund_pending_qs = DepositRequest.objects.filter(
        status=DepositRequest.Status.COMPLETED,
        metadata__refund_requested=True,
        metadata__refund_status='pending'
    ).select_related('user', 'currency', 'payment_method').order_by('-updated_at')
    deposit_refund_pending_count = deposit_refund_pending_qs.count()
    refund_pending_count = refund_pending_qs.count() + deposit_refund_pending_count
    pending_count = base_qs.filter(status=Order.Status.PENDING).count()
    processing_count = base_qs.filter(status=Order.Status.PROCESSING).count()
    completed_count = base_qs.filter(status=Order.Status.COMPLETED).count()
    cancelled_count = base_qs.filter(status__in=[Order.Status.CANCELLED, Order.Status.REFUNDED]).count()
    total_revenue = base_qs.filter(status=Order.Status.COMPLETED).aggregate(total=Sum('total_amount'))['total'] or Decimal('0.00')

    status_counts = {
        'all': total_count,
        'refund_pending': refund_pending_count,
        'processing': processing_count,
        'pending': pending_count,
        'completed': completed_count,
        'cancelled': cancelled_count,
    }

    orders = base_qs.select_related('customer').prefetch_related('items__variant__product').order_by('-created_at')
    q = request.GET.get('q', '').strip()
    status = request.GET.get('status', '').strip()

    if q:
        orders = orders.filter(
            Q(number__icontains=q) | 
            Q(customer__email__icontains=q) | 
            Q(customer__username__icontains=q) | 
            Q(customer__first_name__icontains=q) | 
            Q(customer__last_name__icontains=q) | 
            Q(api_order_id__icontains=q) | 
            Q(shipping_phone__icontains=q)
        )
    if status == 'refund_pending':
        orders = orders.filter(
            Q(metadata__refund_status='pending') | Q(metadata__refund_requested=True)
        ).exclude(
            Q(metadata__refund_status__in=['approved', 'rejected']) |
            Q(status__in=[Order.Status.REFUNDED, Order.Status.CANCELLED])
        )
    elif status:
        orders = orders.filter(status=status)

    if request.GET.get("export") == "excel":
        columns = [
            ("رقم الطلب", lambda o: o.number),
            ("التاريخ", lambda o: o.created_at.strftime("%Y-%m-%d %H:%M")),
            ("العميل", lambda o: o.customer.email),
            ("المنتج", lambda o: o.items.first().variant.product.name if o.items.exists() else ""),
            ("الباقة", lambda o: o.items.first().variant.name if o.items.exists() else ""),
            ("المبلغ", lambda o: o.total_amount),
            ("الحالة", lambda o: o.get_status_display()),
        ]
        return export_to_excel(orders, "Orders", columns)

    paginator = Paginator(orders, 25)
    page_number = request.GET.get('page')
    page_obj = paginator.get_page(page_number)

    return render(request, "site/control_orders_list.html", {
        "orders": page_obj,
        "page_obj": page_obj,
        "query": q,
        "current_status": status,
        "order_status_choices": Order.Status.choices,
        "status_counts": status_counts,
        "refund_pending_count": refund_pending_count,
        "deposit_refund_requests": deposit_refund_pending_qs,
        "deposit_refund_pending_count": deposit_refund_pending_count,
        "total_revenue": total_revenue,
        "total_count": total_count,
    })


@support_required
def control_orders_sync_live_ajax(request):
    """
    Live real-time polling endpoint for /control/orders/.
    Receives order IDs or checks active pending/processing orders.
    Returns JSON with updated statuses, badges, and stats counts.
    """
    store = getattr(request, "store", None)
    if store:
        base_qs = Order.all_objects.filter(store=store)
    else:
        base_qs = Order.all_objects.filter(store__isnull=True)

    order_ids = request.GET.getlist("order_ids[]") or request.POST.getlist("order_ids[]")
    if not order_ids:
        raw_ids = request.GET.get("order_ids") or request.POST.get("order_ids")
        if raw_ids:
            order_ids = [x.strip() for x in raw_ids.split(",") if x.strip()]

    if order_ids:
        targets = list(base_qs.filter(id__in=order_ids))
    else:
        targets = list(base_qs.filter(status__in=[Order.Status.PROCESSING, Order.Status.PENDING])[:20])

    from apps.orders.sync_service import sync_pending_orders_batch
    sync_res = sync_pending_orders_batch(orders_qs=targets, limit=len(targets) or 20)

    results = []
    for order in targets:
        order.refresh_from_db()
        results.append({
            "id": str(order.id),
            "number": order.number,
            "status": order.status,
            "status_display": order.get_status_display(),
            "api_order_id": order.api_order_id or "",
            "is_terminal": order.status in (Order.Status.COMPLETED, Order.Status.CANCELLED, Order.Status.REFUNDED)
        })

    status_counts = {
        'all': base_qs.count(),
        'pending': base_qs.filter(status=Order.Status.PENDING).count(),
        'processing': base_qs.filter(status=Order.Status.PROCESSING).count(),
        'completed': base_qs.filter(status=Order.Status.COMPLETED).count(),
        'cancelled': base_qs.filter(status__in=[Order.Status.CANCELLED, Order.Status.REFUNDED]).count(),
    }

    return JsonResponse({
        "success": True,
        "updated_count": sync_res.get("updated", 0),
        "orders": results,
        "status_counts": status_counts
    })


@support_required
def control_orders_sync_all_view(request):
    """
    Mass-sync action to check and update all pending, processing, and unfinalized
    orders against external providers.
    Supports both AJAX requests and direct POST/GET redirects with Django messages.
    """
    store = getattr(request, "store", None)
    if store:
        base_qs = Order.all_objects.filter(store=store)
    else:
        base_qs = Order.all_objects.filter(store__isnull=True)

    # Fetch non-terminal orders, oldest first
    non_terminal = list(
        base_qs.filter(status__in=[Order.Status.PROCESSING, Order.Status.PENDING])
        .select_related("customer", "store")
        .prefetch_related("items__variant__product", "provider_orders__profile")
        .order_by("created_at")[:150]
    )

    from apps.orders.sync_service import sync_pending_orders_batch
    sync_res = sync_pending_orders_batch(orders_qs=non_terminal, limit=len(non_terminal) or 150)

    checked = sync_res.get("checked", 0)
    updated = sync_res.get("updated", 0)
    completed = sync_res.get("completed", 0)
    cancelled = sync_res.get("cancelled", 0)

    if updated > 0:
        msg_text = f"تم فحص {checked} طلبات قديمة مع المزود: تم تحديث {updated} طلب بنجاح (المكتملة: {completed} | الملغية: {cancelled})."
    else:
        msg_text = f"تم فحص {checked} طلبات مع المزود الخارجي، وجميع الحالات محدثة ومطابقة لردود المزود."

    if request.headers.get("x-requested-with") == "XMLHttpRequest" or request.GET.get("ajax") == "1" or request.POST.get("ajax") == "1":
        return JsonResponse({
            "success": True,
            "checked": checked,
            "updated": updated,
            "completed": completed,
            "cancelled": cancelled,
            "message": msg_text,
            "updated_orders": sync_res.get("updated_orders", [])
        })

    from django.contrib import messages
    if updated > 0:
        messages.success(request, msg_text)
    else:
        messages.info(request, msg_text)

    return redirect("control_orders_list")


@finance_required
def control_wallets_list(request):
    store = getattr(request, "store", None)
    if store:
        wallets = Wallet.objects.filter(user__store=store).select_related('user', 'currency').all().order_by('-updated_at')
    else:
        wallets = Wallet.objects.filter(user__store__isnull=True).select_related('user', 'currency').all().order_by('-updated_at')
        
    q = request.GET.get('q', '')
    if q: wallets = wallets.filter(Q(user__email__icontains=q) | Q(user__first_name__icontains=q))

    if request.GET.get("export") == "excel":
        columns = [
            ("المستخدم", lambda w: w.user.email),
            ("العملة", lambda w: w.currency.code),
            ("الرصيد المتاح", lambda w: w.available_balance),
            ("الديون", lambda w: w.debt_balance),
            ("المجمد", lambda w: w.frozen_balance),
            ("المحجوز", lambda w: w.held_balance),
            ("المعلق", lambda w: w.pending_balance),
        ]
        return export_to_excel(wallets, "Wallets", columns)

    return render(request, "site/control_wallets_list.html", {"wallets": wallets, "query": q})


@admin_required
def control_user_moderate(request, public_uuid):
    store = getattr(request, "store", None)
    from apps.common.tenant_utils import bypass_tenant_filter
    with bypass_tenant_filter():
        if store:
            user = User.all_objects.filter(public_uuid=public_uuid, store=store).first()
            if not user:
                try:
                    user = User.all_objects.filter(Q(pk=public_uuid) | Q(uid=str(public_uuid)), store=store).first()
                except Exception:
                    pass
        else:
            user = User.all_objects.filter(public_uuid=public_uuid).first()
            if not user:
                try:
                    user = User.all_objects.filter(Q(pk=public_uuid) | Q(uid=str(public_uuid))).first()
                except Exception:
                    pass
    if not user:
        raise Http404("No User matches the given query.")
    form = ModerateUserForm(request.POST or None, instance=user)
    if request.method == "POST":
        action = request.POST.get("action")
        if action == "change_email":
            new_email = request.POST.get("new_email", "").strip().lower()
            if new_email and "@" in new_email:
                if User.objects.filter(email=new_email).exclude(id=user.id).exists(): messages.error(request, "هذا البريد مستخدم بالفعل.")
                else: user.email = new_email; user.username = new_email; user.save(); messages.success(request, f"تم تغيير البريد إلى {new_email}")
            return redirect("control_user_moderate", public_uuid=public_uuid)
        elif action == "assign_debt":
            from apps.wallets.services import add_debt, WalletError
            amt_str = request.POST.get("amount", "0")
            reason = request.POST.get("reason", "")
            try:
                amt = Decimal(amt_str)
                add_debt(user.wallet.id, amt, f"admin_debt_{timezone.now().timestamp()}", reason, request.user)
                messages.success(request, f"تم إضافة دين بقيمة {amt} للمستخدم {user.email}")
            except WalletError as e:
                messages.error(request, str(e))
            except Exception as e:
                messages.error(request, f"خطأ أثناء إضافة الدين: {str(e)}")
            return redirect("control_user_moderate", public_uuid=public_uuid)
        elif action == "pay_debt":
            from apps.wallets.services import pay_debt, WalletError
            amt_str = request.POST.get("amount", "0")
            reason = request.POST.get("reason", "")
            try:
                amt = Decimal(amt_str)
                pay_debt(
                    user.wallet.id,
                    amt,
                    f"admin_pay_{timezone.now().timestamp()}",
                    reason or "سداد يدوي للمديونية من الرصيد المتاح",
                    request.user,
                    deduct_from_balance=True,
                    source="admin"
                )
                messages.success(request, f"تم سداد دين بقيمة {amt} للمستخدم {user.email}")
            except WalletError as e:
                messages.error(request, str(e))
            except Exception as e:
                messages.error(request, f"خطأ أثناء سداد الدين: {str(e)}")
            return redirect("control_user_moderate", public_uuid=public_uuid)
        elif action == "cash_deposit":
            from apps.wallets.services import credit_wallet, WalletError
            amt_str = request.POST.get("amount", "0")
            reason = request.POST.get("reason", "")
            try:
                amt = Decimal(amt_str)
                credit_wallet(
                    wallet_id=user.wallet.id,
                    amount=amt,
                    reference=f"cash_dep_{timezone.now().timestamp()}",
                    description=reason or "إيداع نقدي مباشر عبر لوحة التحكم",
                    created_by=request.user,
                    source="admin_cash",
                    reason=reason or "إيداع نقدي مباشر عبر لوحة التحكم"
                )
                messages.success(request, f"تم إيداع مبلغ {amt} نقداً في محفظة العميل {user.email}")
            except WalletError as e:
                messages.error(request, str(e))
            except Exception as e:
                messages.error(request, f"خطأ أثناء الإيداع النقدي: {str(e)}")
            return redirect("control_user_moderate", public_uuid=public_uuid)
        elif action == "reset_otp": user.otp_failed_attempts = 0; user.otp_lockout_until = None; user.otp_resend_count = 0; user.save(); messages.success(request, "تم إعادة ضبط قيود الرمز."); return redirect("control_user_moderate", public_uuid=public_uuid)
        elif action == "reset_2fa": user.totp_enabled = False; user.totp_secret = None; user.save(); messages.success(request, "تم تعطيل 2FA للمستخدم."); return redirect("control_user_moderate", public_uuid=public_uuid)
        elif action == "reset_sp": user.security_password = None; user.security_password_enabled = False; user.save(); messages.success(request, "تم حذف رمز الحماية (SP) للمستخدم بنجاح."); return redirect("control_user_moderate", public_uuid=public_uuid)
        elif action == "reset_password":
            from django.contrib.auth.tokens import default_token_generator
            from apps.accounts.services import send_brevo_email
            
            token = default_token_generator.make_token(user)
            uid = user.id
            reset_url = request.build_absolute_uri(reverse('site_reset_password')) + f"?token={token}&uid={uid}"
            
            from apps.common.email_templates import build_raqamiyat_email_html
            html_content = build_raqamiyat_email_html(
                badge_text="دعم الحساب",
                heading="إعادة تعيين كلمة المرور",
                greeting_name=user.get_full_name() or user.username or "",
                intro_html="تم إرسال رابط إعادة تعيين كلمة المرور لحسابك بناءً على طلبك أو مراجعة الإدارة:",
                cta_text="إعادة تعيين كلمة المرور",
                cta_url=reset_url,
                secondary_note="هذا الرابط صالح لفترة محدودة فقط.",
                preheader="رابط إعادة تعيين كلمة المرور لحسابك في رقميات",
            )
            
            if send_brevo_email(user.email, user.get_full_name() or user.email, "إعادة تعيين كلمة المرور | رقميات", html_content):
                messages.success(request, "تم إرسال رابط إعادة تعيين كلمة المرور بنجاح.")
            else:
                messages.error(request, "فشل إرسال البريد الإلكتروني.")
            return redirect("control_user_moderate", public_uuid=public_uuid)
        elif action == "reset_limits":
            user.daily_deposit_usage = Decimal("0.00")
            user.daily_withdrawal_usage = Decimal("0.00")
            user.last_limit_reset = timezone.now()
            user.save(update_fields=["daily_deposit_usage", "daily_withdrawal_usage", "last_limit_reset"])
            messages.success(request, "تم تصفير جميع حدود الاستخدام اليومي للمستخدم.")
            return redirect("control_user_moderate", public_uuid=public_uuid)

        elif action == "reset_method_limit":
            method_id = request.POST.get("method_id")
            if user.has_custom_limits and method_id in user.custom_payment_limits:
                # Remove custom limit for this method
                user.custom_payment_limits.pop(method_id, None)
                user.save(update_fields=["custom_payment_limits"])
                messages.success(request, f"تم حذف الحد المخصص للوسيلة المحددة للمستخدم.")
            return redirect("control_user_moderate", public_uuid=public_uuid)

        elif action == "update_profile" or not action:
            if form.is_valid():
                form.save()
                messages.success(request, "تم حفظ وتحديث بيانات المستخدم بنجاح.")
                return redirect("control_user_moderate", public_uuid=public_uuid)
            else:
                for field_name, errs in form.errors.items():
                    for err in errs:
                        messages.error(request, f"خطأ في حقل ({field_name}): {err}")
    from apps.payments.models import DepositRequest, WithdrawalRequest
    from apps.orders.models import Order
    from apps.accounts.models import ActivityLog
    from apps.common.tenant_utils import bypass_tenant_filter

    with bypass_tenant_filter():
        recent_deposits = DepositRequest.all_objects.filter(user=user).select_related('payment_method', 'currency').order_by('-created_at')[:20]
        recent_withdrawals = WithdrawalRequest.all_objects.filter(user=user).select_related('payment_method', 'currency').order_by('-created_at')[:20]
        recent_orders = Order.all_objects.filter(customer=user).prefetch_related('items__variant__product').order_by('-created_at')[:20]
        recent_activities = ActivityLog.objects.filter(user=user).order_by('-created_at')[:50]

    return render(request, "site/control_user_moderate.html", {
        "form": form, 
        "user_to_moderate": user,
        "recent_deposits": recent_deposits,
        "recent_withdrawals": recent_withdrawals,
        "recent_orders": recent_orders,
        "recent_activities": recent_activities
    })

@admin_required
def currencies_list(request):
    store = getattr(request, "store", None)
    if store and not Currency.all_objects.filter(store=store).exists():
        global_currencies = Currency.all_objects.filter(store__isnull=True)
        for gc in global_currencies:
            Currency.all_objects.create(
                store=store,
                name=gc.name,
                code=gc.code,
                symbol=gc.symbol,
                buy_rate=gc.buy_rate,
                sell_rate=gc.sell_rate,
                capital_rate=gc.capital_rate,
                conversion_method=gc.conversion_method,
                decimal_places=gc.decimal_places,
                display_order=gc.display_order,
                is_active=gc.is_active,
                is_default=gc.is_default
            )

    if store:
        currencies_qs = Currency.all_objects.filter(store=store).order_by('display_order', 'code')
    else:
        currencies_qs = Currency.all_objects.filter(store__isnull=True).order_by('display_order', 'code')

    if request.method == "POST":
        for c in currencies_qs:
            buy, sell = request.POST.get(f"buy_rate_{c.id}"), request.POST.get(f"sell_rate_{c.id}")
            if buy and sell:
                c.buy_rate, c.sell_rate = Decimal(buy), Decimal(sell)
                c.save(update_fields=["buy_rate", "sell_rate"])
        messages.success(request, "تم حفظ أسعار الصرف بنجاح.")
        return redirect("currencies_list")
    return render(request, "site/currencies_list.html", {"currencies": currencies_qs, "is_tenant": bool(store)})

@admin_required
def currency_create(request):
    store = getattr(request, "store", None)
    curr_instance = Currency(store=store)
    form = CurrencyForm(request.POST or None, instance=curr_instance)
    if request.method == "POST":
        if form.is_valid():
            curr = form.save(commit=False)
            curr.store = store
            curr.save()
            messages.success(request, "تم إضافة العملة بنجاح.")
            return redirect("currencies_list")
        else:
            messages.error(request, "يرجى تصحيح الأخطاء في النموذج أدناه.")
    return render(request, "site/currency_form.html", {
        "form": form,
        "title": "إضافة عملة جديدة",
        "is_tenant": bool(store)
    })

@admin_required
def currency_edit(request, pk):
    store = getattr(request, "store", None)
    if store:
        c = get_object_or_404(Currency.all_objects.filter(store=store), pk=pk)
    else:
        c = get_object_or_404(Currency.all_objects.filter(store__isnull=True), pk=pk)
    form = CurrencyForm(request.POST or None, instance=c)
    if request.method == "POST":
        if form.is_valid():
            curr = form.save(commit=False)
            curr.store = store
            curr.save()
            messages.success(request, "تم تحديث بيانات العملة بنجاح.")
            return redirect("currencies_list")
        else:
            messages.error(request, "يرجى تصحيح الأخطاء في النموذج أدناه.")
    return render(request, "site/currency_form.html", {
        "form": form,
        "currency": c,
        "title": f"تعديل العملة ({c.code})",
        "is_tenant": bool(store)
    })



@support_required
def control_category_edit(request, pk=None):
    category = get_object_or_404(Category, pk=pk) if pk else None
    form = CategoryForm(request.POST or None, request.FILES or None, instance=category)
    if request.method == "POST" and form.is_valid():
        cat = form.save(commit=False)
        if not cat.store:
            cat.store = getattr(request, "store", None)
        cat.save()
        messages.success(request, "تم حفظ التصنيف بنجاح.")
        return redirect("control_categories_list")
    return render(request, "site/control_category_form.html", {"form": form, "category": category})

@support_required
def control_category_delete(request, pk):
    get_object_or_404(Category, pk=pk).delete()
    messages.success(request, "تم حذف التصنيف.")
    return redirect("control_categories_list")

@support_required
def control_category_create_ajax(request):
    name = request.POST.get("name")
    if name:
        store = getattr(request, "store", None)
        cat = Category.objects.create(name=name, store=store)
        return JsonResponse({"status": "success", "id": str(cat.id), "name": cat.name})
    return JsonResponse({"status": "error"}, status=400)

@support_required
@transaction.atomic
def control_product_create(request):
    form = ProductForm(request.POST or None, request.FILES or None)
    if request.method == "POST" and form.is_valid():
        product = form.save(commit=False)
        product.store = getattr(request, "store", None)
        product.save()
        form.save_m2m()

        # Handle gallery uploads
        gallery_files = request.FILES.getlist("gallery_files")
        for f in gallery_files:
            content_type = f.content_type or ""
            if content_type.startswith("video/"):
                ProductImage.objects.create(product=product, video=f)
            else:
                ProductImage.objects.create(product=product, image=f)

        v_json = request.POST.get("variants_json")
        if v_json:
            v_data = json.loads(v_json)
            def safe_decimal(val, default="0"):
                if not val or str(val).strip() == "": return Decimal(default)
                try: return Decimal(str(val))
                except: return Decimal(default)

            for v in v_data:
                ProductVariant.objects.create(
                    product=product,
                    name=v.get('name'),
                    sku=v.get('sku'),
                    price=safe_decimal(v.get('price')),
                    wholesale_price=safe_decimal(v.get('wholesale_price')),
                    vip_price=safe_decimal(v.get('vip_price')),
                    cost=safe_decimal(v.get('cost')),
                    estimated_delivery_minutes=int(v.get('estimated_delivery_minutes', 0) or 0),
                    sort_order=int(v.get('sort_order', 0) or 0),
                    is_active=v.get('is_active', True),
                    is_sale=v.get('is_sale', False),
                    delivery_type=v.get('delivery_type', 'manual')
                )

        redirect_target = request.POST.get("redirect_to_variant_keys")
        if redirect_target:
            return redirect("control_variant_keys", pk=redirect_target)
        return redirect("control_products_list")
    return render(request, "site/control_product_builder.html", {"form": form, "variants_json_data": [], "title": "إنشاء منتج جديد"})

@support_required
@transaction.atomic
def control_product_edit(request, pk):
    product = get_object_or_404(Product, pk=pk); form = ProductForm(request.POST or None, request.FILES or None, instance=product)
    if request.method == "POST" and form.is_valid():
        product = form.save(commit=False)
        product.store = getattr(request, "store", None)
        product.save()
        form.save_m2m()

        # Handle gallery uploads
        gallery_files = request.FILES.getlist("gallery_files")
        for f in gallery_files:
            content_type = f.content_type or ""
            if content_type.startswith("video/"):
                ProductImage.objects.create(product=product, video=f)
            else:
                ProductImage.objects.create(product=product, image=f)

        v_json = request.POST.get("variants_json")
        if v_json:
            v_data = json.loads(v_json); product.variants.exclude(sku__in=[v.get('sku') for v in v_data if v.get('sku')]).delete()
            for v in v_data:
                def safe_decimal(val, default="0"):
                    if not val or str(val).strip() == "": return Decimal(default)
                    try: return Decimal(str(val))
                    except: return Decimal(default)

                ProductVariant.objects.update_or_create(
                    product=product,
                    sku=v.get('sku'),
                    defaults={
                        "name": v.get('name'),
                        "price": safe_decimal(v.get('price')),
                        "wholesale_price": safe_decimal(v.get('wholesale_price')),
                        "vip_price": safe_decimal(v.get('vip_price')),
                        "cost": safe_decimal(v.get('cost')),
                        "estimated_delivery_minutes": int(v.get('estimated_delivery_minutes', 0) or 0),
                        "sort_order": int(v.get('sort_order', 0) or 0),
                        "is_active": v.get('is_active', True),
                        "is_sale": v.get('is_sale', False),
                        "delivery_type": v.get('delivery_type', 'manual')
                    }
                )

        redirect_target = request.POST.get("redirect_to_variant_keys")
        if redirect_target:
            return redirect("control_variant_keys", pk=redirect_target)
        return redirect("control_products_list")
    v_list = [
        {
            "id": str(v.id), "name": v.name, "sku": v.sku, "price": str(v.price), 
            "wholesale_price": str(v.wholesale_price), "vip_price": str(v.vip_price),
            "cost": str(v.cost), "estimated_delivery_minutes": v.estimated_delivery_minutes,
            "sort_order": v.sort_order, "is_active": v.is_active,
            "is_sale": v.is_sale,
            "is_temporarily_disabled": v.is_temporarily_disabled,
            "delivery_type": v.delivery_type,
            "keys_count": v.keys.filter(is_used=False).count()
        } for v in product.variants.all().order_by('sort_order')
    ]
    return render(
        request, 
        "site/control_product_builder.html", 
        {
            "form": form, 
            "product": product, 
            "variants_json_data": v_list, 
            "gallery": product.gallery.all().order_by('sort_order'),
            "title": f"تعديل: {product.name}"
        }
    )


@support_required
def control_product_generate_image(request, pk):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)
    product = get_object_or_404(Product, pk=pk)
    try:
        from apps.catalog.smart_branding import apply_branding_to_product
        success = apply_branding_to_product(product, force=True)
        if success and product.image:
            return JsonResponse({
                "status": "success",
                "message": "تم توليد صورة الأيقونة باحترافية بنجاح!",
                "image_url": product.image.url
            })
        return JsonResponse({"status": "error", "message": "لم نتمكن من توليد الصورة"}, status=400)
    except Exception as e:
        return JsonResponse({"status": "error", "message": str(e)}, status=500)


@support_required
def control_category_generate_image(request, pk):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)
    category = get_object_or_404(Category, pk=pk)
    try:
        from apps.catalog.smart_branding import apply_branding_to_category
        success = apply_branding_to_category(category, force=True)
        if success and category.image:
            return JsonResponse({
                "status": "success",
                "message": "تم توليد وتعيين صورة القسم بنجاح!",
                "image_url": category.image.url
            })
        return JsonResponse({"status": "error", "message": "لم نتمكن من توليد صورة القسم"}, status=400)
    except Exception as e:
        return JsonResponse({"status": "error", "message": str(e)}, status=500)


def _get_bulk_branding_filepath(user_id):
    import tempfile
    safe_uid = str(user_id).replace("-", "_")
    return os.path.join(tempfile.gettempdir(), f"bulk_ai_branding_{safe_uid}.json")

def _write_bulk_branding_progress(user_id, data):
    from django.core.cache import cache
    import json
    import time
    cache_key = f"bulk_ai_branding_{user_id}"
    cache.set(cache_key, data, timeout=3600)
    try:
        fpath = _get_bulk_branding_filepath(user_id)
        tmp_fpath = fpath + ".tmp"
        data_copy = dict(data)
        data_copy["_updated_at"] = time.time()
        with open(tmp_fpath, "w", encoding="utf-8") as f:
            json.dump(data_copy, f)
        os.replace(tmp_fpath, fpath)
    except Exception as e:
        logger.warning("Could not persist branding progress to file: %s", e)

def _read_bulk_branding_progress(user_id):
    from django.core.cache import cache
    import json
    import time
    cache_key = f"bulk_ai_branding_{user_id}"
    data = cache.get(cache_key)
    if data and isinstance(data, dict) and data.get("status") in ("running", "completed"):
        return data
    try:
        fpath = _get_bulk_branding_filepath(user_id)
        if os.path.exists(fpath):
            with open(fpath, "r", encoding="utf-8") as f:
                fdata = json.load(f)
            if time.time() - fdata.get("_updated_at", 0) < 14400:
                return fdata
    except Exception as e:
        logger.warning("Could not read branding progress from file: %s", e)
    return data or {
        "status": "idle",
        "current": 0,
        "total": 0,
        "percent": 0,
        "current_item": "",
        "success_count": 0,
        "fail_count": 0
    }

@support_required
def control_products_bulk_ai_branding(request):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    import threading
    import logging
    from django.db import close_old_connections

    logger = logging.getLogger(__name__)

    mode = request.POST.get("mode", "missing")  # "all" or "missing"
    target = request.POST.get("target", "both")  # "products", "categories", "both"
    store = getattr(request, "store", None)

    if store:
        prod_qs = Product.all_objects.filter(store=store)
        cat_qs = Category.all_objects.filter(store=store)
    else:
        prod_qs = Product.all_objects.filter(store__isnull=True)
        if not prod_qs.exists() or (mode == "missing" and not prod_qs.filter(Q(image="") | Q(image__isnull=True)).exists()):
            prod_qs = Product.all_objects.all()

        cat_qs = Category.all_objects.filter(store__isnull=True)
        if not cat_qs.exists() or (mode == "missing" and not cat_qs.filter(Q(image="") | Q(image__isnull=True)).exists()):
            cat_qs = Category.all_objects.all()

    work_items = []

    # 1. Add categories if requested
    if target in ("categories", "both"):
        for c in cat_qs:
            has_valid_img = bool(c.image)
            if has_valid_img:
                try:
                    if not c.image.storage.exists(c.image.name):
                        has_valid_img = False
                except Exception:
                    pass
            if mode == "all" or not has_valid_img:
                work_items.append({"type": "category", "id": str(c.id), "name": c.name})

    # 2. Add products if requested
    if target in ("products", "both"):
        for p in prod_qs:
            has_valid_img = bool(p.image)
            if has_valid_img:
                try:
                    if not p.image.storage.exists(p.image.name):
                        has_valid_img = False
                except Exception:
                    pass
            if mode == "all" or not has_valid_img:
                work_items.append({"type": "product", "id": str(p.id), "name": p.name})

    total = len(work_items)

    if total == 0:
        return JsonResponse({
            "status": "empty",
            "message": "لا توجد عناصر مطابقة لهذا الخيار (كافة العناصر تملك صوراً بالفعل).",
            "total": 0
        })

    user_id = str(request.user.id)
    _write_bulk_branding_progress(user_id, {
        "status": "running",
        "current": 0,
        "total": total,
        "percent": 0,
        "current_item": "بدء معالجة العناصر...",
        "success_count": 0,
        "fail_count": 0
    })

    force = (mode == "all")

    def process_branding_worker(items, u_id, force_flag):
        close_old_connections()
        from apps.catalog.models import Product, Category
        from apps.catalog.smart_branding import apply_branding_to_product, apply_branding_to_category

        success_c = 0
        fail_c = 0
        t = len(items)
        for idx, item in enumerate(items, start=1):
            try:
                close_old_connections()
                itype = item["type"]
                iid = item["id"]
                iname = item["name"]
                item_label = f"[{'قسم' if itype == 'category' else 'منتج'}]: {iname}"
                _write_bulk_branding_progress(u_id, {
                    "status": "running",
                    "current": idx,
                    "total": t,
                    "percent": int((idx / t) * 100),
                    "current_item": item_label,
                    "success_count": success_c,
                    "fail_count": fail_c
                })

                if itype == "category":
                    obj = Category.all_objects.filter(id=iid).first()
                    res = apply_branding_to_category(obj, force=force_flag) if obj else False
                else:
                    obj = Product.all_objects.filter(id=iid).first()
                    res = apply_branding_to_product(obj, force=force_flag) if obj else False

                if res:
                    success_c += 1
                else:
                    fail_c += 1
            except Exception as e:
                fail_c += 1
                logger.error("Error in bulk branding for %s (%s): %s", itype, iid, e)

        close_old_connections()
        _write_bulk_branding_progress(u_id, {
            "status": "completed",
            "current": t,
            "total": t,
            "percent": 100,
            "current_item": "اكتملت العملية بنجاح!",
            "success_count": success_c,
            "fail_count": fail_c
        })

    thread = threading.Thread(target=process_branding_worker, args=(work_items, user_id, force), daemon=True)
    thread.start()

    target_ar = "الأقسام والمنتجات" if target == "both" else ("الأقسام" if target == "categories" else "المنتجات")
    return JsonResponse({
        "status": "started",
        "total": total,
        "message": f"تم بدء توليد وتعيين الصور لـ {total} عنصر من {target_ar} بنجاح."
    })


@support_required
def control_products_bulk_ai_branding_progress(request):
    data = _read_bulk_branding_progress(str(request.user.id))
    return JsonResponse(data)


@support_required
def control_camera_studio(request):
    """
    Renders the mobile-first Quick Camera Studio:
    Allows merchant to snap photos of physical products directly with their phone camera,
    applies pure white background isolation (#ffffff) and official Raqamiyat hallmark badge,
    and assigns directly to any existing store product or creates a new product.
    """
    store = getattr(request, "store", None)
    if store:
        products_qs = Product.objects.filter(store=store).select_related('category').order_by('name')
        categories = Category.objects.filter(store=store).order_by('name')
    else:
        products_qs = Product.objects.filter(store__isnull=True).select_related('category').order_by('name')
        categories = Category.objects.filter(store__isnull=True).order_by('name')
    
    products_list = []
    for p in products_qs:
        products_list.append({
            "id": str(p.id),
            "name": p.name,
            "category": p.category.name if p.category else "بدون قسم",
            "image_url": p.image.url if p.image else "",
            "price": float(p.price) if hasattr(p, "price") and p.price else 0.0,
        })

    target_product_id = request.GET.get('product_id', '').strip()
    selected_product = None
    if target_product_id:
        target_p = products_qs.filter(id=target_product_id).first()
        if target_p:
            selected_product = {
                "id": str(target_p.id),
                "name": target_p.name,
                "category": target_p.category.name if target_p.category else "بدون قسم",
                "image_url": target_p.image.url if target_p.image else "",
                "price": float(target_p.price) if hasattr(target_p, "price") and target_p.price else 0.0,
            }
    
    context = {
        "products": products_list,
        "categories": categories,
        "total_products": len(products_list),
        "target_product_id": target_product_id,
        "selected_product": selected_product,
    }
    return render(request, "site/control_camera_studio.html", context)


def _issue_app_auth_token(user):
    if not user or not getattr(user, "is_authenticated", False):
        return ""
    from django.core import signing
    return signing.dumps({"uid": str(user.id)}, salt="raqamiyat_app_auth")


def _get_app_user(request):
    user = getattr(request, "user", None)
    if user and user.is_authenticated:
        return user
    token = (request.headers.get("X-App-Auth-Token") or "").strip()
    if not token:
        auth_hdr = (request.headers.get("Authorization") or "").strip()
        if auth_hdr.startswith("Bearer "):
            token = auth_hdr[7:].strip()
    if not token:
        token = (request.GET.get("app_auth_token") or request.POST.get("app_auth_token") or "").strip()
    if not token:
        return None
    try:
        from django.core import signing
        from django.contrib.auth import get_user_model
        from apps.common.tenant_utils import bypass_tenant_filter
        data = signing.loads(token, salt="raqamiyat_app_auth", max_age=30 * 86400)
        UserModel = get_user_model()
        with bypass_tenant_filter():
            return UserModel.all_objects.filter(id=data.get("uid"), is_active=True).first()
    except Exception:
        return None


def _is_app_admin(user, store=None):
    if not user or not getattr(user, "is_authenticated", False):
        return False
    if user.is_superuser or user.is_staff or getattr(user, "role", "") in ("super_admin", "admin", "support"):
        return True
    if store is not None:
        if getattr(store, "owner_id", None) == user.pk:
            return True
        try:
            if user.store_employments.filter(store=store).exists():
                return True
        except Exception:
            pass
    return False


@csrf_exempt
def control_camera_studio_process_ajax(request):
    """
    Receives raw mobile camera snapshot (File or Base64),
    applies professional studio white background isolation and Raqamiyat hallmark,
    and updates the selected product image immediately.
    """
    user = _get_app_user(request)
    store = getattr(request, "store", None)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "message": "يرجى تسجيل الدخول بحساب الإدارة أولاً"}, status=401)
    if not _is_app_admin(user, store):
        return JsonResponse({"status": "error", "message": "غير مصرح لهذه العملية"}, status=403)
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)
    
    import base64
    from apps.catalog.studio_camera import process_camera_product_snapshot
    from django.core.files.base import ContentFile
    from django.utils.text import slugify

    image_file = request.FILES.get("image")
    image_base64 = request.POST.get("image_base64")
    isolate_white = request.POST.get("isolate_white", "true").lower() in ("true", "1", "yes")
    add_hallmark = request.POST.get("add_hallmark", "true").lower() in ("true", "1", "yes")
    product_id = request.POST.get("product_id", "").strip()

    if not image_file and not image_base64:
        return JsonResponse({"status": "error", "message": "لم يتم إرسال أي صورة"}, status=400)

    try:
        if image_file:
            raw_bytes = image_file.read()
        else:
            if "," in image_base64:
                image_base64 = image_base64.split(",", 1)[1]
            raw_bytes = base64.b64decode(image_base64)

        store = getattr(request, "store", None)
        store_name = store.name if store else "Raqamiyat"
        bg_style = request.POST.get("bg_style", "studio_white").strip() or "studio_white"
        filter_mode = request.POST.get("filter_mode", "auto_hdr").strip() or "auto_hdr"
        auto_straighten = request.POST.get("auto_straighten", "true").lower() in ("true", "1", "yes")
        preview_only = request.POST.get("preview_only", "false").lower() in ("true", "1", "yes")

        try:
            manual_rotate = float(request.POST.get("manual_rotate", "0") or 0)
        except (TypeError, ValueError):
            manual_rotate = 0.0

        crop_box = None
        crop_box_raw = (request.POST.get("crop_box") or "").strip()
        if crop_box_raw:
            try:
                parsed_box = json.loads(crop_box_raw)
                if isinstance(parsed_box, list) and len(parsed_box) == 4:
                    crop_box = parsed_box
            except Exception:
                pass

        crop_polygon = None
        crop_poly_raw = (request.POST.get("crop_polygon") or "").strip()
        if crop_poly_raw:
            try:
                parsed_poly = json.loads(crop_poly_raw)
                if isinstance(parsed_poly, list) and len(parsed_poly) >= 3:
                    crop_polygon = parsed_poly
            except Exception:
                pass

        processed_bytes = process_camera_product_snapshot(
            raw_bytes,
            isolate_white=isolate_white,
            add_hallmark=add_hallmark,
            target_size=800,
            store_name=store_name,
            bg_style=bg_style,
            manual_rotate=manual_rotate,
            crop_box=crop_box,
            crop_polygon=crop_polygon,
            auto_straighten=auto_straighten,
            filter_mode=filter_mode,
        )

        preview_b64 = "data:image/jpeg;base64," + base64.b64encode(processed_bytes).decode("utf-8")

        if product_id:
            product = Product.all_objects.filter(id=product_id).first()
            if not product:
                return JsonResponse({"status": "error", "message": "المنتج المحدد غير موجود"}, status=404)

            old_image_url = product.image.url if product.image else ""
            if preview_only:
                return JsonResponse({
                    "status": "success",
                    "preview_only": True,
                    "message": "تمت معاينة صورة الاستوديو بنجاح",
                    "preview_url": preview_b64,
                    "old_image_url": old_image_url,
                    "product_id": str(product.id),
                    "product_name": product.name,
                })

            filename = f"{slugify(product.name) or 'camera_prod'}_{str(product.id)[:8]}_studio.jpg"
            product.image.save(filename, ContentFile(processed_bytes), save=True)

            try:
                from django.core.cache import cache
                cache.delete("api_offline_catalog_data")
            except Exception:
                pass

            return JsonResponse({
                "status": "success",
                "message": f"تمت معالجة وتعيين صورة الاستوديو للمنتج '{product.name}' بنجاح!",
                "image_url": product.image.url,
                "old_image_url": old_image_url,
                "product_id": str(product.id),
                "product_name": product.name
            })
        
        # Return processed preview
        return JsonResponse({
            "status": "success",
            "message": "تمت معالجة الصورة بنجاح على خلفية استوديو احترافية وبشعار رقميات!",
            "preview_url": preview_b64,
            "old_image_url": "",
        })

    except Exception as e:
        logger.exception("Error processing camera snapshot: %s", e)
        return JsonResponse({"status": "error", "message": f"حدث خطأ أثناء معالجة الصورة: {str(e)}"}, status=500)


def control_camera_studio_lookup_product(request):
    """
    Fast lookup of a Product by code (Variant SKU, Product UUID or prefix, api_product_id, or name)
    for the Native Camera Studio and Web Quick Studio.
    """
    import uuid as _uuid
    from django.db.models import Q

    user = _get_app_user(request)
    store = getattr(request, "store", None)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "message": "يرجى تسجيل الدخول بحساب الإدارة أولاً"}, status=401)
    if not _is_app_admin(user, store):
        return JsonResponse({"status": "error", "message": "غير مصرح لهذه العملية"}, status=403)

    code = (request.GET.get("code") or "").strip()
    if not code:
        return JsonResponse({"status": "error", "message": "يرجى إدخال كود المنتج"}, status=400)

    base_qs = Product.objects.filter(store=store) if store else Product.objects.filter(store__isnull=True)
    base_qs = base_qs.select_related("category").prefetch_related("variants")

    product = None
    matched_code = code

    # 1. Exact SKU match on ProductVariant
    variant = ProductVariant.all_objects.filter(sku__iexact=code).select_related("product", "product__category").first()
    if variant and variant.product:
        if (store and variant.product.store_id == store.id) or (not store and variant.product.store_id is None):
            product = variant.product
            matched_code = variant.sku

    # 2. Exact UUID match
    if not product:
        try:
            parsed_uuid = _uuid.UUID(code)
            product = base_qs.filter(id=parsed_uuid).first()
        except ValueError:
            pass

    # 3. Numeric api_product_id match
    if not product and code.isdigit():
        product = base_qs.filter(api_product_id=int(code)).first()

    # 4. UUID prefix match (e.g. first 6-12 chars)
    if not product and len(code) >= 4:
        clean_hex = code.replace("-", "").lower()
        for p in base_qs.only("id", "name", "category_id", "image"):
            if str(p.id).replace("-", "").lower().startswith(clean_hex):
                product = p
                break

    # 5. Fallback partial SKU or name search
    if not product:
        v_partial = ProductVariant.all_objects.filter(sku__icontains=code).select_related("product").first()
        if v_partial and v_partial.product:
            if (store and v_partial.product.store_id == store.id) or (not store and v_partial.product.store_id is None):
                product = v_partial.product
                matched_code = v_partial.sku
        if not product:
            product = base_qs.filter(Q(name__icontains=code)).first()

    if not product:
        return JsonResponse({
            "status": "not_found",
            "message": f"لم يتم العثور على منتج بالكود: {code}",
        }, status=404)

    first_variant = product.variants.first()
    return JsonResponse({
        "status": "success",
        "product": {
            "id": str(product.id),
            "name": product.name,
            "code": first_variant.sku if first_variant and first_variant.sku else str(product.id)[:8].upper(),
            "matched_code": matched_code,
            "category": product.category.name if product.category else "بدون قسم",
            "price": float(product.base_price) if product.base_price else 0.0,
            "image_url": product.image.url if product.image else "",
        }
    })


def api_app_session_info(request):
    """
    Lightweight session/role info for the Native Android App so it knows
    if the user is authenticated and has Admin/Studio privileges.
    Also acts as an active SSO bridge: if Google OAuth completed in Chrome Custom Tabs,
    this endpoint directly upgrades and logs in the calling Android WebView HTTP session.
    """
    user = _get_app_user(request)
    is_auth = bool(user and user.is_authenticated)
    store = getattr(request, "store", None)

    if not is_auth:
        try:
            import time as _time
            from django.core import signing
            from django.core.cache import cache
            from django.contrib.auth import get_user_model
            from apps.common.tenant_utils import bypass_tenant_filter

            matched_uid = None
            app_tid = (request.GET.get("app_tid") or "").strip()[:64]
            if app_tid:
                matched_uid = cache.get(f"app_sso_tid_{app_tid}")
                if not matched_uid:
                    from apps.accounts.models import UserSession
                    recent_cutoff = timezone.now() - timedelta(minutes=15)
                    with bypass_tenant_filter():
                        sess_rec = (
                            UserSession.objects.filter(
                                refresh_jti=f"app_sso:{app_tid[:180]}",
                                is_active=True,
                                updated_at__gte=recent_cutoff,
                            )
                            .order_by("-updated_at")
                            .first()
                        )
                        if sess_rec and sess_rec.user_id:
                            matched_uid = str(sess_rec.user_id)
                            sess_rec.is_active = False
                            sess_rec.save(update_fields=["is_active", "updated_at"])

            ticket = (request.GET.get("ticket") or "").strip()
            if not matched_uid and ticket:
                matched_uid = cache.get(f"app_sso_tkt_{ticket[:64]}")
                if not matched_uid:
                    try:
                        tdata = signing.loads(ticket, salt="raqamiyat_app_ticket", max_age=1800) or {}
                        t_tid = (tdata.get("tid") or "").strip()
                        t_skey = (tdata.get("skey") or "").strip()
                        if t_tid:
                            matched_uid = cache.get(f"app_sso_tid_{t_tid}")
                        if not matched_uid and t_skey:
                            matched_uid = cache.get(f"app_sso_skey_{t_skey}")
                    except Exception:
                        pass

            if not matched_uid and hasattr(request, "session"):
                req_tid = (request.session.get("app_sso_tid") or "").strip()
                if req_tid:
                    matched_uid = cache.get(f"app_sso_tid_{req_tid}")
                if not matched_uid and request.session.session_key:
                    matched_uid = cache.get(f"app_sso_skey_{request.session.session_key}")

            ua = (request.META.get("HTTP_USER_AGENT") or "")
            is_sso_waiting = bool(
                ticket
                or (hasattr(request, "session") and request.session.get("app_sso_pending"))
                or "RaqamiyatAndroid" in ua
                or request.GET.get("app_poll") == "1"
            )
            if not matched_uid and is_sso_waiting:
                client_ip = _get_client_ip_for_sso(request)
                if client_ip:
                    ip_entry = cache.get(f"app_sso_ip_{client_ip}")
                    if isinstance(ip_entry, dict) and (_time.time() - float(ip_entry.get("ts", 0))) < 180:
                        matched_uid = ip_entry.get("uid")

            if matched_uid:
                UserModel = get_user_model()
                with bypass_tenant_filter():
                    synced_user = UserModel.all_objects.filter(id=matched_uid, is_active=True).first()
                if synced_user:
                    synced_user.backend = "apps.stores.auth_backend.TenantModelBackend"
                    login(request, synced_user, backend="apps.stores.auth_backend.TenantModelBackend")
                    request.session["session_scope"] = str(store.pk) if store else "main"
                    request.session["last_activity"] = timezone.now().timestamp()
                    request.session.pop("app_sso_pending", None)
                    request.session.modified = True
                    user = synced_user
                    is_auth = True
                    client_ip = _get_client_ip_for_sso(request)
                    if client_ip:
                        cache.delete(f"app_sso_ip_{client_ip}")
        except Exception as sync_exc:
            logger.warning("api_app_session_info SSO sync warning: %s", sync_exc)

    is_admin = _is_app_admin(user, store) if is_auth else False
    redirect_url = "/control/" if (is_auth and getattr(user, "is_staff", False) and store is None) else "/dashboard/"
    google_ctx = {}
    if not is_auth:
        try:
            google_ctx = _build_app_google_login_context(request, store)
        except Exception:
            google_ctx = {}
    return JsonResponse({
        "is_authenticated": is_auth,
        "username": user.username if is_auth else "",
        "email": getattr(user, "email", "") if is_auth else "",
        "phone": (getattr(user, "phone_number", "") or getattr(user, "phone", "")) if is_auth else "",
        "full_name": (user.get_full_name() or getattr(user, "display_name", "") or user.username) if is_auth else "",
        "is_verified": bool(getattr(user, "is_verified", False) or getattr(user, "kyc_verified", False)) if is_auth else False,
        "is_admin": is_admin,
        "can_manage_studio": is_admin,
        "app_auth_token": _issue_app_auth_token(user) if is_auth else "",
        "redirect_url": redirect_url if is_auth else "",
        "google_login_url": google_ctx.get("app_google_login_url", ""),
        "app_sso_ticket": google_ctx.get("app_sso_ticket", ""),
    })


def _render_android_app_return_response(user, redirect_path="/dashboard/"):
    """
    Renders an auto-returning handoff page from Chrome Custom Tabs back into
    the Raqamiyat Android app WITHOUT any S.browser_fallback_url to /dashboard/
    (preventing Chrome Custom Tabs from staying open and navigating to the site in-browser).
    """
    from django.core import signing
    from django.http import HttpResponse
    from urllib.parse import quote

    token = signing.dumps({"uid": str(user.id)}, salt="raqamiyat_app_sso")
    sep = "&" if "?" in redirect_path else "?"
    intent_path = f"{redirect_path.lstrip('/')}{sep}sso_token={quote(token)}"
    deep_link = f"raqamiyat://auth?token={quote(token)}"
    intent_custom = (
        f"intent://auth?token={quote(token)}"
        f"#Intent;scheme=raqamiyat;package=com.raqamiyat.app;end"
    )
    intent_https = (
        f"intent://raqamiyatapp.com/{intent_path}"
        f"#Intent;scheme=https;package=com.raqamiyat.app;end"
    )
    html = f"""<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width,initial-scale=1">
  <title>تم تسجيل الدخول في تطبيق رقميات</title>
  <style>
    body {{ background:#030712; color:#f8fafc; font-family:sans-serif; display:flex; align-items:center; justify-content:center; min-height:100vh; margin:0; text-align:center; padding:24px; cursor:pointer; }}
    .card {{ background:#111827; border:1px solid #1f2937; border-radius:22px; padding:30px 22px; max-width:390px; width:100%; box-shadow:0 20px 50px rgba(0,0,0,0.6); }}
    .badge {{ width:64px; height:64px; border-radius:50%; background:rgba(16,185,129,0.15); border:2px solid #10b981; color:#10b981; font-size:32px; display:flex; align-items:center; justify-content:center; margin:0 auto 16px; }}
    .btn {{ display:block; width:100%; box-sizing:border-box; margin-top:18px; padding:15px 22px; border-radius:14px; background:linear-gradient(135deg,#22d3ee,#10b981); color:#030712; font-weight:900; font-size:16px; text-decoration:none; box-shadow:0 8px 25px rgba(34,211,238,0.3); }}
    .hint {{ margin-top:14px; color:#94a3b8; font-size:13px; line-height:1.6; }}
  </style>
</head>
<body>
  <div class="card">
    <div class="badge">✓</div>
    <h2 style="margin:0 0 8px;">تم تسجيل الدخول في التطبيق بنجاح!</h2>
    <p style="color:#cbd5e1;font-size:14px;margin:0;">تم تفعيل جلستك داخل تطبيق رقميات تلقائياً.</p>
    <a id="appReturnBtn" class="btn" href="{intent_custom}">العودة إلى التطبيق الآن ⚡</a>
    <p class="hint">اضغط على الزر أعلاه أو اضغط زر <b>الرجوع (✕)</b> أعلى المتصفح للعودة للتطبيق فوراً.</p>
  </div>
  <script>
    (function() {{
      var deepLink = "{deep_link}";
      var intentCustom = "{intent_custom}";
      var intentHttps = "{intent_https}";
      function jumpToApp() {{
        try {{ window.location.replace(deepLink); }} catch (e) {{}}
        setTimeout(function() {{
          try {{ window.location.href = intentCustom; }} catch (e) {{}}
        }}, 180);
        setTimeout(function() {{
          try {{ window.location.href = intentHttps; }} catch (e) {{}}
        }}, 420);
        setTimeout(function() {{
          try {{ window.close(); }} catch (e) {{}}
        }}, 700);
      }}
      jumpToApp();
      document.addEventListener("click", function(ev) {{
        if (!ev.target || !ev.target.closest("#appReturnBtn")) {{
          try {{ window.location.href = intentCustom; }} catch (e) {{}}
        }}
      }});
    }})();
  </script>
</body>
</html>"""
    return HttpResponse(html)


def google_oauth_callback_wrapper(request):
    """
    Handles direct Google OAuth callbacks carrying a signed `state=app_<ticket>`
    (which avoids /accounts/google/login/ Custom-Tab self-routing loops in existing APKs)
    while delegating standard allauth flows to `oauth2_callback`.
    """
    state = (request.GET.get("state") or "").strip()
    if not state.startswith("app_"):
        from allauth.socialaccount.providers.google.views import oauth2_callback
        return oauth2_callback(request)

    import base64
    import json as _json
    import requests as _requests
    from urllib.parse import quote
    from django.core import signing
    from django.contrib.auth import get_user_model
    from django.utils.crypto import get_random_string
    from allauth.socialaccount.models import SocialApp, SocialAccount
    from allauth.account.models import EmailAddress
    from apps.common.tenant_utils import bypass_tenant_filter
    from apps.stores.models import Store

    ticket = state[4:].strip()
    code = (request.GET.get("code") or "").strip()
    if request.GET.get("error") or not code:
        messages.error(request, "تم إلغاء تسجيل الدخول عبر Google أو تعذر إكماله.")
        return redirect("/auth/login/")

    ticket_data = {}
    try:
        ticket_data = signing.loads(ticket, salt="raqamiyat_app_ticket", max_age=900)
    except Exception as exc:
        logger.warning("Invalid/expired Google OAuth app state ticket: %s", exc)

    app_obj = SocialApp.objects.filter(provider="google").first()
    client_id = getattr(settings, "GOOGLE_CLIENT_ID", "") or (app_obj.client_id if app_obj else "")
    client_secret = getattr(settings, "GOOGLE_CLIENT_SECRET", "") or (app_obj.secret if app_obj else "")
    if not client_id or not client_secret:
        logger.error("Google OAuth client credentials missing on server.")
        messages.error(request, "إعدادات تسجيل الدخول عبر Google غير مكتملة.")
        return redirect("/auth/login/")

    platform_url = (getattr(settings, "SITE_URL", "https://raqamiyatapp.com") or "https://raqamiyatapp.com").rstrip("/")
    redirect_uri = f"{platform_url}/accounts/google/login/callback/"

    try:
        token_resp = _requests.post(
            "https://oauth2.googleapis.com/token",
            data={
                "code": code,
                "client_id": client_id,
                "client_secret": client_secret,
                "redirect_uri": redirect_uri,
                "grant_type": "authorization_code",
            },
            timeout=12,
        )
        token_json = token_resp.json() if token_resp.content else {}
    except Exception as exc:
        logger.exception("Google token exchange error: %s", exc)
        messages.error(request, "تعذر الاتصال بخدمة Google، يرجى المحاولة مجدداً.")
        return redirect("/auth/login/")

    access_token = token_json.get("access_token")
    id_token = token_json.get("id_token")
    if not access_token and not id_token:
        logger.warning("Google token exchange failed: %s", token_json)
        messages.error(request, "فشل التحقق من حساب Google، يرجى المحاولة مرة أخرى.")
        return redirect("/auth/login/")

    userinfo = {}
    if access_token:
        try:
            ui_resp = _requests.get(
                "https://www.googleapis.com/oauth2/v3/userinfo",
                headers={"Authorization": f"Bearer {access_token}"},
                timeout=10,
            )
            if ui_resp.ok:
                userinfo = ui_resp.json() or {}
        except Exception as exc:
            logger.warning("Google userinfo fetch warning: %s", exc)

    if (not userinfo.get("email")) and id_token and "." in id_token:
        try:
            payload_b64 = id_token.split(".")[1]
            payload_b64 += "=" * (-len(payload_b64) % 4)
            claims = _json.loads(base64.urlsafe_b64decode(payload_b64).decode("utf-8"))
            if isinstance(claims, dict):
                userinfo.update(claims)
        except Exception:
            pass

    email = (userinfo.get("email") or "").strip().lower()
    if not email:
        messages.error(request, "لم يقم Google بتزويد البريد الإلكتروني للحساب.")
        return redirect("/auth/login/")

    first_name = (userinfo.get("given_name") or "").strip()
    last_name = (userinfo.get("family_name") or "").strip()
    google_uid = str(userinfo.get("sub") or userinfo.get("id") or email)

    active_store = getattr(request, "store", None)
    if not active_store and ticket_data.get("store_id"):
        with bypass_tenant_filter():
            active_store = Store.objects.filter(pk=ticket_data.get("store_id")).first()

    UserModel = get_user_model()
    with bypass_tenant_filter():
        if active_store:
            from django.db.models import Q
            is_owner = bool(active_store.owner and active_store.owner.email.lower() == email)
            admin_user = (
                UserModel.all_objects.filter(email__iexact=email, store__isnull=True)
                .filter(Q(is_superuser=True) | Q(is_staff=True) | Q(role__in=["super_admin", "admin"]))
                .first()
            )
            if is_owner:
                user = active_store.owner
            elif admin_user:
                user = admin_user
            else:
                user = UserModel.all_objects.filter(email__iexact=email, store=active_store).first()
                if not user:
                    user = UserModel.objects.create_user(
                        email=email,
                        username=email,
                        password=get_random_string(32),
                        first_name=first_name,
                        last_name=last_name,
                        store=active_store,
                        email_verified=True,
                        is_active=True,
                    )
        else:
            user = UserModel.all_objects.filter(email__iexact=email, store__isnull=True).first()
            if not user:
                user = UserModel.objects.create_user(
                    email=email,
                    username=email,
                    password=get_random_string(32),
                    first_name=first_name,
                    last_name=last_name,
                    store=None,
                    email_verified=True,
                    is_active=True,
                )

    get_or_create_wallet(user)

    needs_save = False
    if not user.email_verified:
        user.email_verified = True
        needs_save = True
    if not user.is_active:
        user.is_active = True
        needs_save = True
    if not user.first_name and first_name:
        user.first_name = first_name
        needs_save = True
    if not user.last_name and last_name:
        user.last_name = last_name
        needs_save = True
    if needs_save:
        user.save()

    try:
        EmailAddress.objects.update_or_create(
            user=user,
            email=user.email,
            defaults={"verified": True, "primary": True},
        )
        acc = SocialAccount.objects.filter(provider="google", uid=google_uid).first()
        if not acc:
            SocialAccount.objects.create(
                user=user,
                provider="google",
                uid=google_uid,
                extra_data=userinfo,
            )
        else:
            if acc.user_id != user.id:
                acc.user = user
            acc.extra_data = userinfo
            acc.save()
    except Exception as exc:
        logger.warning("SocialAccount/EmailAddress sync warning: %s", exc)

    prev_session_key = getattr(request.session, "session_key", None)
    user.backend = "apps.stores.auth_backend.TenantModelBackend"
    login(request, user, backend="apps.stores.auth_backend.TenantModelBackend")
    request.session["session_scope"] = str(active_store.pk) if active_store else "main"
    request.session["last_activity"] = timezone.now().timestamp()

    from_app = bool(ticket_data.get("from_app"))
    if not ticket and from_app:
        try:
            from django.core.cache import cache
            client_ip = _get_client_ip_for_sso(request)
            if client_ip:
                ticket = cache.get(f"app_sso_pending_ip_{client_ip}") or ""
        except Exception:
            pass

    if from_app:
        _bind_user_to_app_ticket(request, user, ticket)

    if active_store:
        sso_token = signing.dumps({"uid": str(user.id)}, salt="raqamiyat_app_sso")
        target_domain = active_store.custom_domain or f"{active_store.subdomain}.raqamiyatapp.com"
        target_url = f"https://{target_domain}/dashboard/?sso_token={quote(sso_token)}"
        return redirect(
            f"{platform_url}/auth/sso-callback/?store_id={active_store.pk}&subdomain={active_store.subdomain}&next={quote(target_url)}"
        )

    ua = request.META.get("HTTP_USER_AGENT", "") or ""
    if not from_app or "RaqamiyatNativeAndroid" in ua:
        return redirect("/")

    return _render_android_app_return_response(user, redirect_path="/dashboard/")


def app_sso_handoff(request):
    """
    Entry & handoff endpoint for Android App Google Sign-In:
    - If called with `?start=google` or without a `ticket` (fresh tap on "Sign in with Google" from the app),
      ALWAYS redirects straight to Google's official OAuth account picker (`prompt=select_account`, `state=app_<ticket>`),
      even if the phone's browser already has a logged-in website session!
    - After Google finishes, `google_oauth_callback_wrapper` binds the session and bounces straight back to `raqamiyat://auth?token=...`.
    """
    from urllib.parse import quote
    from django.core import signing

    ticket = (request.GET.get("ticket") or "").strip()
    start_mode = (request.GET.get("start") or "").strip().lower()

    # Fresh Google Sign-In request from the Android App -> jump straight to Google Account Picker
    if start_mode == "google" or not ticket:
        try:
            ctx = _build_app_google_login_context(
                request,
                active_store=getattr(request, "store", None),
                force_from_app=True,
            )
            google_url = ctx.get("app_google_login_url")
            if google_url:
                return redirect(google_url)
        except Exception as exc:
            logger.warning("Failed to build direct Google OAuth URL in app_sso_handoff: %s", exc)

    from_app = False
    if ticket:
        try:
            tdata = signing.loads(ticket, salt="raqamiyat_app_ticket", max_age=900)
            from_app = bool(tdata.get("from_app"))
        except Exception:
            from_app = False
    if not ticket:
        try:
            from django.core.cache import cache
            client_ip = _get_client_ip_for_sso(request)
            if client_ip:
                cached_t = cache.get(f"app_sso_pending_ip_{client_ip}") or ""
                if cached_t:
                    ticket = cached_t
                    from_app = True
        except Exception:
            pass

    if not request.user or not request.user.is_authenticated:
        handoff_target = f"/auth/app-sso-handoff/?ticket={quote(ticket)}" if ticket else "/auth/app-sso-handoff/"
        return redirect(f"/auth/login/?next={quote(handoff_target)}")

    if from_app:
        _bind_user_to_app_ticket(request, request.user, ticket)

    ua = request.META.get("HTTP_USER_AGENT", "") or ""
    if not from_app or "RaqamiyatNativeAndroid" in ua:
        return redirect("/")

    return _render_android_app_return_response(request.user, redirect_path="/dashboard/")


def app_sso_exchange(request):
    """
    Called inside the Android App WebView with the signed token from `intent://` or `raqamiyat://auth`.
    Logs the user into the Android App's own CookieManager session.
    """
    from django.core import signing
    from django.contrib.auth import get_user_model, login
    from apps.common.tenant_utils import bypass_tenant_filter

    token = (request.GET.get("token") or "").strip()
    wants_json = (
        request.GET.get("format") == "json"
        or request.headers.get("X-Requested-With") == "XMLHttpRequest"
        or "RaqamiyatNativeAndroid" in (request.META.get("HTTP_USER_AGENT") or "")
    )
    if not token:
        if wants_json:
            return JsonResponse({"status": "error", "message": "رمز المصادقة مفقود"}, status=400)
        return redirect("/auth/login/")

    try:
        data = signing.loads(token, salt="raqamiyat_app_sso", max_age=900)
        UserModel = get_user_model()
        with bypass_tenant_filter():
            user = UserModel.all_objects.filter(id=data.get("uid"), is_active=True).first()
        if user:
            user.backend = "apps.stores.auth_backend.TenantModelBackend"
            login(request, user, backend="apps.stores.auth_backend.TenantModelBackend")
            active_store = getattr(request, "store", None)
            request.session["session_scope"] = str(active_store.pk) if active_store else "main"
            request.session["last_activity"] = timezone.now().timestamp()
            if wants_json:
                is_admin = _is_app_admin(user, active_store)
                return JsonResponse({
                    "status": "success",
                    "is_authenticated": True,
                    "username": user.username,
                    "email": getattr(user, "email", ""),
                    "full_name": user.get_full_name() or getattr(user, "display_name", "") or user.username,
                    "is_admin": is_admin,
                    "can_manage_studio": is_admin,
                    "app_auth_token": _issue_app_auth_token(user),
                })
            messages.success(request, "تم تسجيل الدخول في تطبيق رقميات بنجاح ⚡")
            return redirect("/dashboard/")
    except Exception as exc:
        logger.warning("App SSO exchange failed: %s", exc)
        if wants_json:
            return JsonResponse({"status": "error", "message": "انتهت صلاحية جلسة المصادقة"}, status=400)

    return redirect("/auth/login/")


def android_assetlinks_json(request):
    """
    Returns an empty App Links verification list so Android browsers (Chrome, etc.)
    always keep website navigation (/catalog/, /dashboard/orders/, etc.) inside the browser
    instead of hijacking clicks into the Android app.
    The Android app uses its dedicated custom scheme (raqamiyat://) and onResume() polling.
    """
    return JsonResponse([], safe=False)


def _resolve_latest_apk_version_code() -> int:
    """
    Resolves the latest successfully published Android APK build number (`versionCode`).
    Automatically tracks completed `status=success` GitHub Actions runs of `build_apk.yml`
    (cached for 3 minutes to stay well under rate limits), with persistent file/cache fallback
    and optional `ANDROID_APP_VERSION_CODE` setting/env override.
    """
    import json as _json
    import os
    import requests as http_requests
    from django.core.cache import cache

    cache_key = "raqamiyat_latest_apk_vcode_v1"
    persist_key = "raqamiyat_latest_apk_vcode_persist_v1"
    cached_val = cache.get(cache_key)
    if isinstance(cached_val, int) and cached_val > 0:
        return cached_val

    raw_env_code = str(
        getattr(settings, "ANDROID_APP_VERSION_CODE", "")
        or os.environ.get("ANDROID_APP_VERSION_CODE", "")
        or ""
    ).strip()
    env_code = int(raw_env_code) if raw_env_code.isdigit() else 0
    base_code = max(256, env_code)
    resolved = base_code

    last_good = cache.get(persist_key)
    if isinstance(last_good, int) and last_good > resolved:
        resolved = last_good

    vcode_file = os.path.join(settings.MEDIA_ROOT, "apk", ".latest_version_code")
    try:
        if os.path.exists(vcode_file):
            with open(vcode_file, "r", encoding="utf-8") as vf:
                file_code = int((vf.read() or "0").strip() or 0)
                if file_code > resolved:
                    resolved = file_code
    except Exception:
        pass

    try:
        headers = {"User-Agent": "RaqamiyatBackend/1.0", "Accept": "application/vnd.github+json"}
        gh_token = (os.environ.get("GITHUB_TOKEN") or "").strip()
        if gh_token:
            headers["Authorization"] = f"Bearer {gh_token}"
        resp = http_requests.get(
            "https://api.github.com/repos/RamiQassas/store/actions/workflows/build_apk.yml/runs?branch=master&status=success&per_page=1",
            headers=headers,
            timeout=4,
        )
        if resp.status_code == 200:
            data = _json.loads(resp.text or "{}")
            runs = data.get("workflow_runs") or []
            if runs:
                gh_num = int(runs[0].get("run_number") or 0)
                if gh_num > resolved:
                    resolved = gh_num
                elif gh_num > base_code and last_good is None:
                    resolved = max(resolved, gh_num)
                try:
                    os.makedirs(os.path.dirname(vcode_file), exist_ok=True)
                    with open(vcode_file, "w", encoding="utf-8") as vf:
                        vf.write(str(resolved))
                except Exception:
                    pass
    except Exception:
        pass

    cache.set(persist_key, resolved, 7 * 24 * 3600)
    cache.set(cache_key, resolved, 180)
    return resolved


def api_app_version_info(request):
    """
    Returns live app/platform sync & version metadata for mandatory update checks
    inside the Native Android App. Every new published APK build automatically
    increments `version_code` while keeping `version_name` locked at "1.0.0",
    enforcing an immediate mandatory update gate on older builds.
    """
    from apps.common.auto_deploy import get_local_commit_sha
    platform_url = (getattr(settings, "SITE_URL", "https://raqamiyatapp.com") or "https://raqamiyatapp.com").rstrip("/")
    latest_code = _resolve_latest_apk_version_code()
    return JsonResponse({
        "status": "ok",
        "version_code": latest_code,
        "version_name": "1.0.0",
        "live_sync": True,
        "commit": get_local_commit_sha(),
        "apk_url": "https://github.com/RamiQassas/store/releases/download/v1.0.0-apk/Raqamiyat-Release.apk",
        "aab_url": "https://github.com/RamiQassas/store/releases/download/v1.0.0-apk/Raqamiyat-Release.aab",
        "local_apk_url": f"{platform_url}/download/app/?direct=1",
        "download_page_url": f"{platform_url}/download/app/",
        "force_update": True,
        "release_notes": "يتوفر تحديث جديد لتطبيق رقميات يتضمن تحسينات الأداء والأمان وتطوير تجربة الشراء والدفع الفوري. يرجى التحديث لآخر إصدار للمتابعة.",
    })


def api_app_notifications(request):
    """
    Returns broadcast notifications (updates, promos, discounts, custom messages)
    plus personal user notifications if authenticated, for the Native Android App.
    Strictly filters out and purges automated security/intrusion/500 audit alerts.
    """
    from datetime import timedelta
    from django.db.models import Q
    from apps.notifications.models import AppBroadcastNotification, Notification

    now = timezone.now()
    recent_cutoff = now - timedelta(minutes=15)

    # Hard suppression of automated security/intrusion/scanner/500 alerts
    SECURITY_NOISE_KEYWORDS = (
        "اختراق", "هجوم", "تم صد", "تنبيه أمني", "إنذار أمني",
        "خطأ في الخادم", "500", "audit-logs", "ماسح آلي", "مشبوه",
    )

    items = []
    broadcasts = AppBroadcastNotification.objects.filter(is_active=True).order_by("-created_at")[:15]
    for b in broadcasts:
        title_str = str(b.title or "")
        if any(kw in title_str for kw in SECURITY_NOISE_KEYWORDS):
            continue
        is_recent = bool(b.created_at and b.created_at >= recent_cutoff)
        items.append({
            "id": f"b_{b.id}",
            "source": "broadcast",
            "category": b.category,
            "title": b.title,
            "body": b.body,
            "action_url": b.action_url or "",
            "should_push": is_recent,
            "created_at": b.created_at.isoformat() if b.created_at else "",
        })

    user = _get_app_user(request)
    if user and user.is_authenticated:
        # Purge any historical automated security/intrusion/500 alerts for this user
        try:
            Notification.objects.filter(user=user).filter(
                Q(action_url__icontains="audit-logs")
                | Q(title__icontains="اختراق")
                | Q(title__icontains="هجوم")
                | Q(title__icontains="تم صد")
                | Q(title__icontains="خطأ في الخادم")
                | Q(title__icontains="تنبيه أمني")
            ).delete()
        except Exception:
            pass

        personals = Notification.objects.filter(
            user=user,
            channel=Notification.Channel.IN_APP
        ).order_by("-created_at")[:15]
        for n in personals:
            title_str = str(n.title or "")
            url_str = str(n.action_url or "")
            if any(kw in title_str or kw in url_str for kw in SECURITY_NOISE_KEYWORDS):
                continue
            cat = "custom"
            if isinstance(n.metadata, dict) and n.metadata.get("app_category"):
                cat = n.metadata.get("app_category")
            is_recent = bool(not n.is_read and n.created_at and n.created_at >= recent_cutoff)
            items.append({
                "id": f"n_{n.id}",
                "source": "personal",
                "category": cat,
                "title": n.title,
                "body": n.body,
                "action_url": n.action_url or "",
                "is_read": n.is_read,
                "should_push": is_recent,
                "created_at": n.created_at.isoformat() if n.created_at else "",
            })

    items.sort(key=lambda x: x.get("created_at", ""), reverse=True)
    return JsonResponse({"status": "success", "notifications": items[:25]})


def _resolve_abs_app_url(request, raw_url):
    if not raw_url:
        return ""
    s = str(raw_url).strip()
    if not s or s == "None":
        return ""
    if s.startswith("http://") or s.startswith("https://"):
        return s
    platform_url = (getattr(settings, "SITE_URL", "https://raqamiyatapp.com") or "https://raqamiyatapp.com").rstrip("/")
    if s.startswith("/"):
        return f"{platform_url}{s}"
    return f"{platform_url}/{s}"


def api_app_gateway_logo(request, provider):
    """
    Guaranteed raster (PNG/JPEG) logo endpoint for Android Glide image loader.
    Serves any uploaded non-SVG gateway/method logo first, then official static raster logos,
    or generates a crisp high-DPI PNG badge via Pillow so Android never receives an unrenderable .svg.
    """
    import io
    import os
    from django.http import HttpResponse
    from apps.common.tenant_utils import bypass_tenant_filter
    from apps.payments.models import PaymentGatewayIntegration, PaymentMethod

    prov = str(provider or "").strip().lower()
    if prov == "shamcash":
        prov = "sham_cash"
    elif prov in ("mtn", "cash_mobile"):
        prov = "mtn_pay"
    elif prov in ("syriatel", "syriatelcash"):
        prov = "syriatel_cash"

    candidate_files = []
    with bypass_tenant_filter():
        for g in PaymentGatewayIntegration.all_objects.filter(provider=prov).order_by("-is_active", "-updated_at"):
            if g.logo and g.logo.name and not g.logo.name.lower().endswith(".svg"):
                try:
                    candidate_files.append(g.logo.path)
                except Exception:
                    pass
        kw = "شام" if prov == "sham_cash" else ("mtn" if prov == "mtn_pay" else ("سيريتل" if prov == "syriatel_cash" else ("بيميرا" if prov == "paymera" else prov)))
        for pm in PaymentMethod.all_objects.filter(name__icontains=kw).order_by("-is_active", "-updated_at"):
            if pm.logo and pm.logo.name and not pm.logo.name.lower().endswith(".svg"):
                try:
                    candidate_files.append(pm.logo.path)
                except Exception:
                    pass

    if prov == "mtn_pay":
        candidate_files.extend([
            os.path.join(settings.BASE_DIR, "apps", "site", "static", "site", "img", "brands", "cash-mobile.jpg"),
            os.path.join(settings.BASE_DIR, "staticfiles", "site", "img", "brands", "cash-mobile.jpg"),
        ])
    elif prov == "syriatel_cash":
        candidate_files.extend([
            os.path.join(settings.BASE_DIR, "apps", "site", "static", "site", "img", "brands", "syriatel-cash.png"),
            os.path.join(settings.BASE_DIR, "apps", "catalog", "assets", "brands", "syriatel.png"),
            os.path.join(settings.BASE_DIR, "staticfiles", "site", "img", "brands", "syriatel-cash.png"),
        ])
    elif prov == "paymera":
        candidate_files.extend([
            os.path.join(settings.MEDIA_ROOT, "payment-methods", "logos", "paymera.png"),
            os.path.join(settings.BASE_DIR, "media", "payment-methods", "logos", "paymera.png"),
        ])
    elif prov == "sham_cash":
        candidate_files.extend([
            os.path.join(settings.MEDIA_ROOT, "payment-methods", "logos", "shamcash.png"),
            os.path.join(settings.MEDIA_ROOT, "payment-methods", "logos", "shamcash.jpg"),
            os.path.join(settings.BASE_DIR, "apps", "site", "static", "site", "img", "brands", "shamcash.png"),
        ])

    for path_item in candidate_files:
        if path_item and os.path.isfile(path_item):
            try:
                ext = os.path.splitext(path_item)[1].lower()
                ctype = "image/png" if ext == ".png" else ("image/webp" if ext == ".webp" else "image/jpeg")
                with open(path_item, "rb") as f:
                    raw = f.read()
                resp = HttpResponse(raw, content_type=ctype)
                resp["Cache-Control"] = "public, max-age=3600"
                return resp
            except Exception:
                pass

    # Generate crisp 192x192 PNG brand icon via Pillow
    try:
        from PIL import Image, ImageDraw, ImageFont
        img = Image.new("RGBA", (192, 192), (0, 0, 0, 0))
        draw = ImageDraw.Draw(img)
        if prov == "sham_cash":
            bg_top, bg_bot, label = (0, 201, 167), (0, 131, 176), "SC"
        elif prov == "mtn_pay":
            bg_top, bg_bot, label = (255, 203, 5), (230, 168, 0), "MTN"
        elif prov == "syriatel_cash":
            bg_top, bg_bot, label = (220, 38, 38), (153, 27, 27), "SYR"
        elif prov == "paymera":
            bg_top, bg_bot, label = (59, 130, 246), (29, 78, 216), "PAY"
        else:
            bg_top, bg_bot, label = (212, 168, 83), (180, 130, 40), "RQ"

        for y in range(192):
            t = y / 191.0
            r = int(bg_top[0] * (1 - t) + bg_bot[0] * t)
            g_c = int(bg_top[1] * (1 - t) + bg_bot[1] * t)
            b = int(bg_top[2] * (1 - t) + bg_bot[2] * t)
            draw.line([(0, y), (191, y)], fill=(r, g_c, b, 255))

        mask = Image.new("L", (192, 192), 0)
        ImageDraw.Draw(mask).rounded_rectangle([(0, 0), (191, 191)], radius=42, fill=255)
        out = Image.new("RGBA", (192, 192), (0, 0, 0, 0))
        out.paste(img, (0, 0), mask)
        d2 = ImageDraw.Draw(out)
        txt_col = (15, 23, 42, 255) if prov == "mtn_pay" else (255, 255, 255, 255)
        try:
            font = ImageFont.truetype("arialbd.ttf", 64 if len(label) <= 2 else 52)
        except Exception:
            font = ImageFont.load_default()
        bbox = d2.textbbox((0, 0), label, font=font)
        tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
        d2.text(((192 - tw) / 2, (192 - th) / 2 - 6), label, fill=txt_col, font=font)
        buf = io.BytesIO()
        out.save(buf, format="PNG")
        resp = HttpResponse(buf.getvalue(), content_type="image/png")
        resp["Cache-Control"] = "public, max-age=1800"
        return resp
    except Exception:
        return HttpResponse(status=404)


def _get_app_syp_currency_and_rates(store=None):
    from decimal import Decimal
    from apps.common.models import Currency
    from apps.common.tenant_utils import bypass_tenant_filter

    syp_curr = None
    with bypass_tenant_filter():
        if store:
            syp_curr = Currency.all_objects.filter(store=store, code="SYP", is_active=True).first()
        if not syp_curr:
            syp_curr = (
                Currency.all_objects.filter(store__isnull=True, code="SYP", is_active=True).first()
                or Currency.all_objects.filter(code="SYP", is_active=True).first()
                or Currency.all_objects.filter(code="SYP").first()
            )

    buy_rate = Decimal("14500.00")
    sell_rate = Decimal("14000.00")
    if syp_curr:
        try:
            br = Decimal(str(syp_curr.buy_rate or "0"))
            sr = Decimal(str(syp_curr.sell_rate or "0"))
            if br > Decimal("1"):
                buy_rate = br
            if sr > Decimal("1"):
                sell_rate = sr
            elif br > Decimal("1"):
                sell_rate = br
        except Exception:
            pass
    return syp_curr, float(buy_rate), float(sell_rate)


def _compute_mtn_fee_equation(syp_amount_val):
    from decimal import Decimal
    try:
        amt_major = Decimal(str(syp_amount_val or "0"))
        fee = None
        if amt_major >= Decimal("0"):
            if amt_major <= Decimal("9.99"):
                fee = Decimal("0.75")
            elif amt_major <= Decimal("99.99"):
                fee = Decimal("1")
            elif amt_major <= Decimal("199.99"):
                fee = Decimal("1.5")
            elif amt_major <= Decimal("50000"):
                fee = Decimal("2")
        if fee is not None:
            tot = amt_major + fee
            a_s = f"{amt_major.normalize():f}".rstrip("0").rstrip(".") if "." in f"{amt_major.normalize():f}" else f"{amt_major.normalize():f}"
            f_s = f"{fee.normalize():f}".rstrip("0").rstrip(".") if "." in f"{fee.normalize():f}" else f"{fee.normalize():f}"
            t_s = f"{tot.normalize():f}".rstrip("0").rstrip(".") if "." in f"{tot.normalize():f}" else f"{tot.normalize():f}"
            return float(fee), float(tot), f"{a_s} + {f_s} = {t_s} ل.س"
    except Exception:
        pass
    return 0.0, float(syp_amount_val or 0), ""


def _get_saved_mtn_phones_for_user(user):
    if not user or not getattr(user, "is_authenticated", False):
        return []
    try:
        from apps.payments.models import MTNPayInvoiceRecord
        prev_phones = (
            MTNPayInvoiceRecord.objects.filter(user=user)
            .exclude(customer_phone="")
            .order_by("-updated_at")
            .values_list("customer_phone", flat=True)[:20]
        )
        seen = set()
        out = []
        for raw_p in prev_phones:
            digits = "".join(c for c in str(raw_p or "") if c.isdigit())
            if digits.startswith("963") and len(digits) == 12:
                local10 = "0" + digits[3:]
            elif digits.startswith("00963") and len(digits) == 14:
                local10 = "0" + digits[5:]
            else:
                local10 = digits
            if len(local10) == 10 and local10.startswith(("094", "095", "096")) and local10 not in seen:
                seen.add(local10)
                out.append(local10)
                if len(out) >= 3:
                    break
        return out
    except Exception:
        return []


def _build_app_gateways_payload(request, user=None):
    """
    Dynamically builds the complete list of payment gateways and deposit methods
    for the current store/platform with real uploaded logos, Arabic titles, currencies,
    limits, fees, and live Coming Soon / Maintenance flags.
    """
    from decimal import Decimal
    from apps.common.models import Currency
    from apps.common.tenant_utils import bypass_tenant_filter
    from apps.payments.models import PaymentGatewayIntegration, PaymentMethod

    req_store = getattr(request, "store", None)
    store_filter = {"store": req_store} if req_store else {"store__isnull": True}
    syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)

    gateways_out = []
    covered_pm_ids = set()
    covered_providers = set()

    with bypass_tenant_filter():
        usd_curr = (
            Currency.all_objects.filter(code="USD", is_active=True, **store_filter).first()
            or Currency.all_objects.filter(code="USD").first()
        )
        gw_list = list(
            PaymentGatewayIntegration.all_objects.filter(is_active=True, **store_filter)
        )

        def _gw_sort_key(g):
            order_map = {"sham_cash": 0, "mtn_pay": 1, "syriatel_cash": 2, "paymera": 3, "baniyas_crypto": 4}
            blocked_rank = 1 if (g.is_coming_soon or g.is_maintenance_mode) else 0
            return (order_map.get(g.provider, 9), blocked_rank, g.name or "")

        gw_list.sort(key=_gw_sort_key)

        for gw in gw_list:
            if gw.provider in covered_providers:
                continue
            covered_providers.add(gw.provider)

            pm = PaymentMethod.all_objects.filter(gateway=gw, is_active=True, **store_filter).first()
            if pm:
                covered_pm_ids.add(str(pm.id))

            if gw.provider == "sham_cash":
                default_title = "شام كاش (ShamCash)"
                default_sub = "دفع وشحن فوري مباشر عبر تطبيق شام كاش (USD / SYP)"
                default_currs = ["USD", "SYP"]
            elif gw.provider == "mtn_pay":
                default_title = "كاش موبايل (Cash Mobile)"
                default_sub = "دفع فوري عبر رقم هاتف MTN ورمز التحقق SMS"
                default_currs = ["SYP", "USD"]
            elif gw.provider == "syriatel_cash":
                default_title = "سيريتل كاش (Syriatel Cash)"
                default_sub = "دفع فوري عبر رقم سيريتل كاش ورمز التحقق OTP"
                default_currs = ["SYP", "USD"]
            elif gw.provider == "paymera":
                default_title = "بيميرا (Paymera)"
                default_sub = "بوابة الدفع الإلكتروني المباشرة والفورية"
                default_currs = ["SYP", "USD"]
            else:
                default_title = gw.name or gw.get_provider_display()
                default_sub = "بوابة دفع إلكترونية فورية"
                default_currs = ["USD", "SYP"]

            clean_gw_name = gw.name if (gw.name and not any(ch in gw.name for ch in ("\ufffd", "?"))) else ""
            clean_pm_name = pm.name if (pm and pm.name and not any(ch in pm.name for ch in ("\ufffd", "?"))) else ""
            title = clean_gw_name or clean_pm_name or default_title
            subtitle = (pm.description.strip() if (pm and pm.description and pm.description.strip()) else "") or default_sub

            raw_logo = ""
            if gw.logo:
                try:
                    if gw.logo.name and "shamcash.svg" not in gw.logo.name:
                        raw_logo = gw.logo.url
                except Exception:
                    pass
            if not raw_logo and pm and pm.logo:
                try:
                    if pm.logo.name and "shamcash.svg" not in pm.logo.name:
                        raw_logo = pm.logo.url
                except Exception:
                    pass
            if not raw_logo and getattr(gw, "logo_url", None):
                cand = str(gw.logo_url).strip()
                if not cand.lower().endswith(".svg"):
                    raw_logo = cand
            if not raw_logo or raw_logo.lower().endswith(".svg"):
                raw_logo = f"/api/app/gateway-logo/{gw.provider}/"
            logo_ver = int(gw.updated_at.timestamp()) if getattr(gw, "updated_at", None) else 1
            if pm and getattr(pm, "updated_at", None):
                logo_ver = max(logo_ver, int(pm.updated_at.timestamp()))
            sep_v = "&" if "?" in raw_logo else "?"
            logo_abs = _resolve_abs_app_url(request, f"{raw_logo}{sep_v}v={logo_ver}")

            currs = ["SYP"] if syp_curr else list(default_currs)

            min_usd, max_usd = 1.0, 10000.0
            min_syp, max_syp = round(syp_buy_rate), round(10000.0 * syp_buy_rate)
            if pm:
                try:
                    u_min, u_max = pm.get_effective_deposit_limits(user=user, currency=usd_curr)
                    min_usd, max_usd = float(u_min), float(u_max)
                except Exception:
                    pass
                if syp_curr:
                    try:
                        s_min, s_max = pm.get_effective_deposit_limits(user=user, currency=syp_curr)
                        min_syp, max_syp = float(s_min), float(s_max)
                    except Exception:
                        pass
            if gw.provider == "mtn_pay":
                max_syp = min(max_syp, 50000.0)
                max_usd = round(max_syp / max(syp_buy_rate, 1.0), 2)
            elif gw.provider == "syriatel_cash" and not (pm and pm.is_unlimited):
                max_syp = min(max_syp, 50000.0)
                max_usd = round(max_syp / max(syp_buy_rate, 1.0), 2)

            is_maint = bool(gw.is_maintenance_mode or (pm and pm.is_maintenance_mode))
            is_soon = bool(gw.is_coming_soon)
            is_unavail = bool(is_maint or is_soon)
            badge = "قيد الصيانة" if is_maint else ("قريباً" if is_soon else "فوري ⚡")
            unavail_msg = gw.unavailable_message if gw.is_temporarily_unavailable else (
                f"وسيلة الدفع {title} قيد الصيانة حالياً." if is_maint else ""
            )

            fee_pct = 0.0
            fee_fix = 0.0
            if pm and isinstance(pm.deposit_fee_settings, dict) and pm.deposit_fee_settings.get("enabled", True):
                try:
                    fee_pct = float(pm.deposit_fee_settings.get("percent", 0) or 0)
                    fee_fix = float(pm.deposit_fee_settings.get("fixed", 0) or 0)
                except Exception:
                    pass

            gateways_out.append({
                "id": str(gw.id),
                "payment_method_id": str(pm.id) if pm else "",
                "code": gw.provider,
                "provider": gw.provider,
                "type": "gateway",
                "name": title,
                "subtitle": subtitle,
                "logo_url": logo_abs,
                "currencies": currs,
                "for_deposit": bool(gw.can_deposit and (not pm or pm.can_deposit)),
                "for_checkout": True,
                "min_usd": min_usd,
                "max_usd": max_usd,
                "min_syp": min_syp,
                "max_syp": max_syp,
                "fee_percent": fee_pct,
                "fee_fixed": fee_fix,
                "is_coming_soon": is_soon,
                "is_maintenance_mode": is_maint,
                "is_unavailable": is_unavail,
                "badge_label": badge,
                "unavailable_message": unavail_msg,
                "instructions": "",
                "static_rows": [],
                "form_fields": [],
                "qr_url": "",
            })

        # Also include active manual/custom PaymentMethods configured on the site (e.g. bank/crypto/transfers)
        manual_pms = PaymentMethod.all_objects.filter(
            is_active=True, can_deposit=True, **store_filter
        ).order_by("display_order", "name")
        for pm in manual_pms:
            if str(pm.id) in covered_pm_ids:
                continue
            if pm.gateway_id and pm.gateway and pm.gateway.provider in covered_providers:
                continue
            if pm.requires_kyc and (not user or not getattr(user, "is_authenticated", False) or not getattr(user, "is_verified", False)):
                continue

            raw_logo = ""
            if pm.logo:
                try:
                    if not pm.logo.name.lower().endswith(".svg"):
                        raw_logo = pm.logo.url
                except Exception:
                    pass
            if not raw_logo:
                raw_logo = "/api/app/gateway-logo/raqamiyat/"
            pm_ver = int(pm.updated_at.timestamp()) if getattr(pm, "updated_at", None) else 1
            sep_pm = "&" if "?" in raw_logo else "?"
            logo_abs = _resolve_abs_app_url(request, f"{raw_logo}{sep_pm}v={pm_ver}")
            pm_currs = [c.code.upper() for c in pm.supported_currencies.all() if c.code] or ["USD", "SYP"]

            min_usd, max_usd = float(pm.deposit_min_amount or 1), float(pm.deposit_max_amount or 10000)
            min_syp, max_syp = round(min_usd * syp_buy_rate), round(max_usd * syp_buy_rate)
            try:
                u_min, u_max = pm.get_effective_deposit_limits(user=user, currency=usd_curr)
                min_usd, max_usd = float(u_min), float(u_max)
                if syp_curr:
                    s_min, s_max = pm.get_effective_deposit_limits(user=user, currency=syp_curr)
                    min_syp, max_syp = float(s_min), float(s_max)
            except Exception:
                pass

            static_rows = []
            if isinstance(pm.deposit_info_schema, dict) and isinstance(pm.deposit_info_schema.get("rows"), list):
                static_rows = pm.deposit_info_schema.get("rows")
            form_fields = []
            if isinstance(pm.deposit_form_schema, dict) and isinstance(pm.deposit_form_schema.get("fields"), list):
                form_fields = pm.deposit_form_schema.get("fields")

            fee_pct = 0.0
            fee_fix = 0.0
            if isinstance(pm.deposit_fee_settings, dict) and pm.deposit_fee_settings.get("enabled", True):
                try:
                    fee_pct = float(pm.deposit_fee_settings.get("percent", 0) or 0)
                    fee_fix = float(pm.deposit_fee_settings.get("fixed", 0) or 0)
                except Exception:
                    pass

            is_maint = bool(pm.is_maintenance_mode)
            gateways_out.append({
                "id": str(pm.id),
                "payment_method_id": str(pm.id),
                "code": f"manual:{pm.id}",
                "provider": f"manual:{pm.id}",
                "type": "manual",
                "name": pm.name,
                "subtitle": (pm.description or pm.method_type or "إيداع وتحويل مباشر").strip(),
                "logo_url": logo_abs,
                "currencies": pm_currs,
                "for_deposit": True,
                "for_checkout": False,
                "min_usd": min_usd,
                "max_usd": max_usd,
                "min_syp": min_syp,
                "max_syp": max_syp,
                "fee_percent": fee_pct,
                "fee_fixed": fee_fix,
                "is_coming_soon": False,
                "is_maintenance_mode": is_maint,
                "is_unavailable": is_maint,
                "badge_label": "قيد الصيانة" if is_maint else (pm.method_type or "تحويل"),
                "unavailable_message": f"وسيلة الدفع {pm.name} قيد الصيانة حالياً." if is_maint else "",
                "instructions": pm.deposit_instructions or "",
                "static_rows": static_rows,
                "form_fields": form_fields,
                "qr_url": _resolve_abs_app_url(request, pm.deposit_qr_image.url) if pm.deposit_qr_image else "",
            })

    return gateways_out


def _wallet_balances_dict(wallet, syp_curr, syp_buy_rate):
    from decimal import Decimal
    avail = Decimal(str(wallet.available_balance or "0"))
    pending = Decimal(str(wallet.pending_balance or "0"))
    held = Decimal(str((wallet.held_balance or Decimal("0")) + (wallet.frozen_balance or Decimal("0"))))
    debt = Decimal(str(wallet.debt_balance or "0"))

    w_code = wallet.currency.code.upper() if wallet.currency and wallet.currency.code else "USD"
    if w_code == "USD":
        avail_usd = float(avail)
        pending_usd = float(pending)
        held_usd = float(held)
        debt_usd = float(debt)
    else:
        try:
            avail_usd = float(wallet.currency.to_base(avail, "deposit"))
            pending_usd = float(wallet.currency.to_base(pending, "deposit"))
            held_usd = float(wallet.currency.to_base(held, "deposit"))
            debt_usd = float(wallet.currency.to_base(debt, "deposit"))
        except Exception:
            avail_usd = float(avail)
            pending_usd = float(pending)
            held_usd = float(held)
            debt_usd = float(debt)

    if syp_curr:
        try:
            avail_syp = float(syp_curr.from_base(Decimal(str(avail_usd)), "deposit"))
            pending_syp = float(syp_curr.from_base(Decimal(str(pending_usd)), "deposit"))
        except Exception:
            avail_syp = round(avail_usd * syp_buy_rate, 0)
            pending_syp = round(pending_usd * syp_buy_rate, 0)
    else:
        avail_syp = round(avail_usd * syp_buy_rate, 0)
        pending_syp = round(pending_usd * syp_buy_rate, 0)

    return {
        "balance": round(avail_usd, 2),
        "balance_usd": round(avail_usd, 2),
        "balance_syp": round(avail_syp, 0),
        "available_balance_usd": round(avail_usd, 2),
        "available_balance_syp": round(avail_syp, 0),
        "pending_balance_usd": round(pending_usd, 2),
        "pending_balance_syp": round(pending_syp, 0),
        "held_balance_usd": round(held_usd, 2),
        "debt_balance_usd": round(debt_usd, 2),
        "wallet_currency": w_code,
    }


def api_app_wallet_info(request):
    """
    Returns live wallet balances (USD & SYP), exchange rates, all platform payment
    gateways with real logos and status flags, saved MTN phones, and recent transactions.
    """
    req_store = getattr(request, "store", None)
    syp_curr, syp_buy_rate, syp_sell_rate = _get_app_syp_currency_and_rates(req_store)
    user = _get_app_user(request)
    is_auth = bool(user and user.is_authenticated)
    gateways = _build_app_gateways_payload(request, user=user if is_auth else None)

    shamcash_on = any(g["code"] == "sham_cash" and not g["is_unavailable"] for g in gateways)
    paymera_on = any(g["code"] == "paymera" and not g["is_unavailable"] for g in gateways)
    mtn_pay_on = any(g["code"] == "mtn_pay" and not g["is_unavailable"] for g in gateways)
    syriatel_cash_on = any(g["code"] == "syriatel_cash" and not g["is_unavailable"] for g in gateways)

    quick_amounts_data = {"USD": [5, 10, 20, 50, 100, 250, 500], "SYP": [10000, 25000, 50000, 100000, 250000, 500000]}
    try:
        from apps.accounts.models import KYCSettings
        qa = KYCSettings.get_settings().get_quick_amounts()
        if isinstance(qa, dict) and qa:
            quick_amounts_data = qa
    except Exception:
        pass
    quick_usd = [str(v) for v in (quick_amounts_data.get("USD") or [5, 10, 20, 50, 100])]
    quick_syp = [str(v) for v in (quick_amounts_data.get("SYP") or [10000, 25000, 50000, 100000])]

    if not is_auth:
        google_ctx = {}
        try:
            google_ctx = _build_app_google_login_context(request, req_store)
        except Exception:
            pass
        return JsonResponse({
            "status": "ok",
            "is_authenticated": False,
            "syp_rate": syp_buy_rate,
            "syp_buy_rate": syp_buy_rate,
            "syp_sell_rate": syp_sell_rate,
            "gateways": gateways,
            "quick_amounts": quick_amounts_data,
            "quick_amounts_usd": quick_usd,
            "quick_amounts_syp": quick_syp,
            "shamcash_enabled": shamcash_on,
            "paymera_enabled": paymera_on,
            "mtn_pay_enabled": mtn_pay_on,
            "syriatel_cash_enabled": syriatel_cash_on,
            "google_login_url": google_ctx.get("app_google_login_url", ""),
        })

    from apps.wallets.services import get_or_create_wallet
    from apps.payments.models import DepositRequest

    wallet = get_or_create_wallet(user)
    bal_data = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)

    recent_ops = []
    try:
        deps = DepositRequest.all_objects.filter(user=user).select_related("payment_method", "currency").order_by("-created_at")[:12]
        for d in deps:
            st_map = {
                "completed": "مكتمل",
                "pending": "قيد الانتظار",
                "under_review": "قيد المراجعة",
                "rejected": "مرفوض",
                "refunded": "مسترد",
            }
            d_code = d.currency.code.upper() if d.currency and d.currency.code else "USD"
            if d_code == "SYP":
                amt_syp = float(d.amount)
            else:
                try:
                    usd_eq = d.currency.to_base(d.amount, "deposit") if d.currency else d.amount
                    amt_syp = float(syp_curr.from_base(usd_eq, "deposit")) if syp_curr else round(float(usd_eq) * syp_buy_rate, 0)
                except Exception:
                    amt_syp = round(float(d.amount) * syp_buy_rate, 0)
            recent_ops.append({
                "id": str(d.id),
                "kind": "deposit",
                "title": f"شحن عبر {d.payment_method.name}" if d.payment_method else "شحن المحفظة",
                "amount": float(amt_syp),
                "amount_syp": float(amt_syp),
                "currency": "SYP",
                "status": d.status,
                "status_ar": st_map.get(d.status, d.get_status_display()),
                "reference": d.transaction_id or "",
                "created_at": timezone.localtime(d.created_at).strftime("%Y-%m-%d %H:%M") if d.created_at else "",
            })
    except Exception:
        pass

    from apps.payments.views_syriatel import get_saved_syriatel_phones_for_user
    is_admin = _is_app_admin(user, req_store)
    resp = {
        "status": "success",
        "is_authenticated": True,
        "currency": "USD",
        "syp_rate": syp_buy_rate,
        "syp_buy_rate": syp_buy_rate,
        "syp_sell_rate": syp_sell_rate,
        "shamcash_enabled": shamcash_on,
        "paymera_enabled": paymera_on,
        "mtn_pay_enabled": mtn_pay_on,
        "syriatel_cash_enabled": syriatel_cash_on,
        "gateways": gateways,
        "quick_amounts": quick_amounts_data,
        "quick_amounts_usd": quick_usd,
        "quick_amounts_syp": quick_syp,
        "saved_mtn_phones": _get_saved_mtn_phones_for_user(user),
        "saved_syriatel_phones": get_saved_syriatel_phones_for_user(user),
        "recent_transactions": recent_ops,
        "app_auth_token": _issue_app_auth_token(user),
        "user": {
            "username": user.username,
            "full_name": user.get_full_name() or getattr(user, "display_name", "") or user.username,
            "email": getattr(user, "email", ""),
            "phone": getattr(user, "phone_number", "") or getattr(user, "phone", ""),
            "is_verified": bool(getattr(user, "is_verified", False) or getattr(user, "kyc_verified", False)),
            "is_admin": is_admin,
        },
    }
    resp.update(bal_data)
    return JsonResponse(resp)


@csrf_exempt
def api_app_payment_deposit(request):
    """
    Initiates an API gateway deposit (ShamCash, MTN Cash Mobile, Paymera) or submits
    a manual PaymentMethod deposit request directly from inside the Native Android App.
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً لإتمام الدفع"}, status=401)

    import json as _json
    from decimal import Decimal, InvalidOperation
    from apps.common.models import Currency
    from apps.payments.models import DepositRequest, PaymentMethod
    from apps.payments.gateways import gateway_for, PaymentGatewayError

    try:
        if request.content_type and "application/json" in request.content_type:
            payload = _json.loads(request.body.decode("utf-8") or "{}")
        else:
            payload = request.POST
    except Exception:
        payload = request.POST

    provider = str(payload.get("provider", "")).strip()
    idem_key = str(request.headers.get("X-Idempotency-Key") or payload.get("idempotency_key") or "").strip()
    if idem_key:
        from django.core.cache import cache
        lock_k = f"app_dep_idem_{user.id}_{idem_key[:64]}"
        if not cache.add(lock_k, "1", timeout=45):
            return JsonResponse({"status": "error", "message": "جاري معالجة طلب الإيداع بالفعل، يرجى الانتظار لثوانٍ وعدم تكرار الضغط."}, status=429)
    provider_low = provider.lower()
    if provider_low == "shamcash":
        provider_low = "sham_cash"
    elif provider_low in ("mtn", "cash_mobile"):
        provider_low = "mtn_pay"
    elif provider_low in ("syriatel", "syriatelcash"):
        provider_low = "syriatel_cash"

    try:
        amount = Decimal(str(payload.get("amount", "0")).strip())
    except (InvalidOperation, ValueError):
        return JsonResponse({"status": "error", "message": "المبلغ غير صالح"}, status=400)

    if amount <= 0:
        return JsonResponse({"status": "error", "message": "يجب أن يكون المبلغ أكبر من صفر"}, status=400)

    curr_code = str(payload.get("currency_code") or payload.get("currency") or "SYP").strip().upper()
    store = getattr(request, "store", None)
    pm_store_filter = {"store": store} if store else {"store__isnull": True}

    currency = (
        Currency.all_objects.filter(code=curr_code, is_active=True, **pm_store_filter).first()
        or Currency.all_objects.filter(code=curr_code, is_active=True).first()
        or Currency.all_objects.filter(code=curr_code).first()
        or Currency.all_objects.filter(is_active=True).first()
    )

    # Support manual deposit method ("manual:<uuid>") or explicit payment_method_id
    pm_id = str(payload.get("payment_method_id", "")).strip()
    if provider_low.startswith("manual:"):
        pm_id = provider.split(":", 1)[1].strip()

    if provider_low.startswith("manual:") or (pm_id and provider_low not in ("sham_cash", "paymera", "mtn_pay", "syriatel_cash", "baniyas_crypto")):
        pm = PaymentMethod.all_objects.filter(id=pm_id, is_active=True, can_deposit=True, **pm_store_filter).first()
        if not pm:
            return JsonResponse({"status": "error", "message": "وسيلة الإيداع غير متاحة حالياً"}, status=400)
        if pm.is_maintenance_mode:
            return JsonResponse({"status": "error", "message": f"وسيلة الدفع {pm.name} قيد الصيانة حالياً."}, status=400)

        tx_ref = str(payload.get("reference_number") or payload.get("sender_info") or "").strip()
        dyn_fields = payload.get("dynamic_fields") if isinstance(payload.get("dynamic_fields"), dict) else {}
        note_text = str(payload.get("customer_note") or "").strip()

        deposit = DepositRequest.objects.create(
            user=user,
            store=store,
            payment_method=pm,
            amount=amount,
            final_amount=amount,
            currency=currency,
            status=DepositRequest.Status.PENDING,
            sender_identifier=tx_ref[:150] if tx_ref else "",
            customer_note=note_text or "طلب إيداع من تطبيق رقميات للأندرويد",
            dynamic_data=dyn_fields,
            metadata={"payment_provider": f"manual:{pm.id}", "from_android_app": True},
        )
        deposit.calculate_fees()
        deposit.save(update_fields=["fee_amount", "final_amount"])
        return JsonResponse({
            "status": "success",
            "payment_mode": "manual",
            "provider": f"manual:{pm.id}",
            "deposit_id": str(deposit.id),
            "bill_no": deposit.transaction_id or str(deposit.id)[:8].upper(),
            "amount": str(deposit.amount),
            "currency": currency.code if currency else curr_code,
            "message": "تم استلام طلب الإيداع بنجاح! سيتم مراجعته وإضافة الرصيد إلى محفظتك قريباً.",
        })

    if provider_low not in ("sham_cash", "paymera", "mtn_pay", "syriatel_cash", "baniyas_crypto"):
        return JsonResponse({"status": "error", "message": "بوابة الدفع المحددة غير مدعومة حالياً"}, status=400)

    pm = PaymentMethod.all_objects.filter(is_active=True, gateway__provider=provider_low, **pm_store_filter).first()
    if not pm:
        kw_map = "شام" if provider_low == "sham_cash" else ("mtn" if provider_low == "mtn_pay" else ("سيريتل" if provider_low == "syriatel_cash" else "بيميرا"))
        pm = PaymentMethod.all_objects.filter(is_active=True, name__icontains=kw_map, **pm_store_filter).first()
    if not pm:
        pm = PaymentMethod.all_objects.filter(is_active=True, **pm_store_filter).first()
    if not pm:
        return JsonResponse({"status": "error", "message": "لا توجد وسيلة دفع مفعلة حالياً لهذا المتجر"}, status=400)
    if pm.gateway and pm.gateway.is_temporarily_unavailable:
        return JsonResponse({"status": "error", "message": pm.gateway.unavailable_message}, status=400)
    if pm.is_maintenance_mode:
        return JsonResponse({"status": "error", "message": f"وسيلة الدفع {pm.name} قيد الصيانة حالياً، تم إيقاف الإيداع مؤقتاً."}, status=400)

    deposit = DepositRequest.objects.create(
        user=user,
        store=store,
        payment_method=pm,
        amount=amount,
        final_amount=amount,
        currency=currency,
        status=DepositRequest.Status.PENDING,
        customer_note=f"دفع عبر التطبيق ({provider_low})",
        metadata={"payment_provider": provider_low, "from_android_app": True},
    )
    deposit.calculate_fees()
    deposit.save(update_fields=["fee_amount", "final_amount"])

    try:
        gw = gateway_for(provider_low)
        res = gw.create_payment(deposit, request=request)
        raw_pay_url = res.get("paymentUrl") or res.get("url") or deposit.metadata.get("shamcash_url") or deposit.metadata.get("paymera_url") or ""
        payment_url = _resolve_abs_app_url(request, raw_pay_url) if raw_pay_url else ""
        bill_no = res.get("billNo") or deposit.gateway_payment_id or ""

        if provider_low == "mtn_pay":
            inv_num = res.get("invoice_number") or (deposit.metadata or {}).get("mtn_invoice_number")
            syp_amt = (deposit.metadata or {}).get("syp_amount") or float(deposit.amount)
            fee_syp, total_syp, eq_str = _compute_mtn_fee_equation(syp_amt)
            return JsonResponse({
                "status": "success",
                "payment_mode": "mtn_native",
                "provider": "mtn_pay",
                "deposit_id": str(deposit.id),
                "mtn_invoice_number": int(inv_num) if inv_num else 0,
                "syp_amount": float(syp_amt),
                "mtn_fee_syp": fee_syp,
                "mtn_total_syp": total_syp,
                "mtn_equation": eq_str,
                "saved_mtn_phones": _get_saved_mtn_phones_for_user(user),
                "payment_url": payment_url,
                "bill_no": str(inv_num or bill_no),
                "amount": str(deposit.amount),
                "currency": currency.code if currency else "SYP",
                "message": "تم تجهيز فاتورة كاش موبايل، أدخل رقم هاتف MTN لإرسال رمز التأكيد.",
            })

        if provider_low == "syriatel_cash":
            from apps.payments.views_syriatel import get_saved_syriatel_phones_for_user
            tx_id = res.get("transaction_id") or (deposit.metadata or {}).get("syriatel_transaction_id") or bill_no
            syp_amt = (deposit.metadata or {}).get("syp_amount") or float(deposit.amount)
            return JsonResponse({
                "status": "success",
                "payment_mode": "syriatel_native",
                "provider": "syriatel_cash",
                "deposit_id": str(deposit.id),
                "transaction_id": str(tx_id),
                "syp_amount": float(syp_amt),
                "saved_syriatel_phones": get_saved_syriatel_phones_for_user(user),
                "payment_url": payment_url,
                "bill_no": str(tx_id),
                "amount": str(deposit.amount),
                "currency": currency.code if currency else "SYP",
                "message": "تم تجهيز عملية سيريتل كاش، أدخل رقم سيريتل كاش لإرسال رمز التأكيد (OTP).",
            })

        return JsonResponse({
            "status": "success",
            "payment_mode": "gateway",
            "provider": provider_low,
            "deposit_id": str(deposit.id),
            "payment_url": payment_url,
            "bill_no": str(bill_no),
            "amount": str(deposit.amount),
            "currency": currency.code if currency else "USD",
            "message": "تم إنشاء رابط الدفع بنجاح",
        })
    except PaymentGatewayError as exc:
        deposit.status = DepositRequest.Status.REJECTED
        deposit.admin_note = str(exc)
        deposit.save(update_fields=["status", "admin_note"])
        return JsonResponse({"status": "error", "message": f"{exc}"}, status=400)
    except Exception as exc:
        logger.exception("App payment init error: %s", exc)
        return JsonResponse({"status": "error", "message": f"تعذر بدء عملية الدفع: {exc}"}, status=500)


def api_app_payment_status(request, pk):
    """Checks and verifies a ShamCash, MTN Cash Mobile, or Paymera deposit status from the Native Android App."""
    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "message": "غير مصرح"}, status=401)

    from apps.payments.models import DepositRequest
    from apps.payments.gateways import gateway_for
    from apps.wallets.services import get_or_create_wallet

    deposit = DepositRequest.all_objects.filter(id=pk, user=user).first()
    if not deposit:
        return JsonResponse({"status": "error", "message": "العملية غير موجودة"}, status=404)

    provider = (deposit.metadata or {}).get("payment_provider", "sham_cash")
    if deposit.status != DepositRequest.Status.COMPLETED and not str(provider).startswith("manual:"):
        try:
            gw = gateway_for("sham_cash" if provider == "shamcash" else provider)
            gw.verify_payment(deposit)
            deposit.refresh_from_db()
        except Exception as exc:
            logger.warning("App payment verify warning for %s: %s", pk, exc)

    req_store = getattr(request, "store", None)
    syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)
    wallet = get_or_create_wallet(user)
    bal_data = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)
    resp = {
        "status": "success",
        "deposit_status": deposit.status,
        "is_completed": deposit.status == DepositRequest.Status.COMPLETED,
        "wallet_balance": bal_data["available_balance_usd"],
        "currency": "USD",
    }
    resp.update(bal_data)
    return JsonResponse(resp)


@csrf_exempt
def api_app_mtn_initiate(request):
    """
    100% Native Android endpoint to initiate MTN Cash Mobile phone payment (`pos_web/payment_phone/initiate`).
    Sends SMS verification code to the user's 10-digit MTN phone number.
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً"}, status=401)

    import json as _json
    from apps.payments.models import MTNPayInvoiceRecord
    from apps.payments.mtn_pay import MTNPaymentClient, MTNPayError
    from apps.payments.views_mtn import _expire_invoice_if_needed

    try:
        payload = _json.loads(request.body.decode("utf-8") or "{}") if request.body else request.POST
    except Exception:
        payload = request.POST

    try:
        inv_num = int(str(payload.get("invoice_number") or "0").strip())
    except ValueError:
        inv_num = 0
    phone = str(payload.get("phone") or "").strip()

    invoice = MTNPayInvoiceRecord.objects.filter(invoice_number=inv_num, user=user).first()
    if not invoice:
        return JsonResponse({"status": "error", "message": "الفاتورة غير موجودة أو غير صالحة"}, status=404)

    is_expired, remaining_sec = _expire_invoice_if_needed(invoice)
    if is_expired:
        return JsonResponse({"status": "error", "expired": True, "message": "انتهت مهلة الفاتورة (10 دقائق)، يرجى إنشاء عملية جديدة."}, status=400)

    client = MTNPaymentClient(invoice.terminal)
    try:
        client.initiate_phone_payment(invoice_number=invoice.invoice_number, customer_phone=phone)
        invoice.refresh_from_db()
        return JsonResponse({
            "status": "success",
            "message": "تم إرسال رمز التحقق SMS إلى رقم هاتفك بنجاح.",
            "invoice_number": invoice.invoice_number,
            "operation_number": invoice.operation_number,
            "remaining_seconds": remaining_sec,
        })
    except MTNPayError as exc:
        return JsonResponse({"status": "error", "message": str(exc)}, status=400)
    except Exception as exc:
        logger.exception("Native MTN initiate error: %s", exc)
        return JsonResponse({"status": "error", "message": "تعذر الاتصال ببوابة كاش موبايل حالياً، حاول مجدداً."}, status=500)


@csrf_exempt
def api_app_mtn_confirm(request):
    """
    100% Native Android endpoint to confirm MTN Cash Mobile SMS OTP (`pos_web/payment_phone/confirm`).
    Completes the deposit or product order immediately and returns updated balances / order keys.
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً"}, status=401)

    import json as _json
    from apps.payments.models import MTNPayInvoiceRecord
    from apps.payments.mtn_pay import MTNPaymentClient, MTNPayError
    from apps.payments.views_mtn import _expire_invoice_if_needed
    from apps.wallets.services import get_or_create_wallet

    try:
        payload = _json.loads(request.body.decode("utf-8") or "{}") if request.body else request.POST
    except Exception:
        payload = request.POST

    try:
        inv_num = int(str(payload.get("invoice_number") or "0").strip())
    except ValueError:
        inv_num = 0
    sms_code = str(payload.get("code") or "").strip()

    invoice = MTNPayInvoiceRecord.objects.filter(invoice_number=inv_num, user=user).first()
    if not invoice:
        return JsonResponse({"status": "error", "message": "الفاتورة غير موجودة أو غير صالحة"}, status=404)

    is_expired, _ = _expire_invoice_if_needed(invoice)
    if is_expired:
        return JsonResponse({"status": "error", "expired": True, "message": "انتهت مهلة الفاتورة وتم إغلاقها تلقائياً."}, status=400)

    client = MTNPaymentClient(invoice.terminal)
    try:
        updated_inv, _ = client.confirm_phone_payment(invoice_number=invoice.invoice_number, sms_code=sms_code)
        req_store = getattr(request, "store", None)
        syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)
        wallet = get_or_create_wallet(user)
        bal_data = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)

        order_id = str(updated_inv.order_id) if updated_inv.order_id else ""
        order_number = updated_inv.order.number if updated_inv.order else ""
        fulfillment_items = {}
        if updated_inv.order:
            try:
                updated_inv.order.refresh_from_db()
                from apps.site.templatetags.site_tags import clean_fulfillment_items
                fulfillment_items = dict(clean_fulfillment_items(updated_inv.order.fulfillment_data))
            except Exception:
                pass

        resp = {
            "status": "success",
            "is_paid": updated_inv.is_paid,
            "message": "تم تأكيد الدفع عبر كاش موبايل بنجاح!",
            "invoice_number": updated_inv.invoice_number,
            "transaction_id": updated_inv.transaction_id or "",
            "order_id": order_id,
            "order_number": order_number,
            "fulfillment": fulfillment_items,
        }
        resp.update(bal_data)
        return JsonResponse(resp)
    except MTNPayError as exc:
        invoice.refresh_from_db()
        return JsonResponse({
            "status": "error",
            "abuse_remaining": invoice.abuse_remaining,
            "message": str(exc),
        }, status=400)
    except Exception as exc:
        logger.exception("Native MTN confirm error: %s", exc)
        return JsonResponse({"status": "error", "message": "تعذر تأكيد رمز التحقق حالياً، حاول مجدداً."}, status=500)


@csrf_exempt
def api_app_syriatel_request(request):
    """
    Native Android endpoint for Syriatel Cash Step 2 (`paymentRequest`).
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً"}, status=401)

    import json as _json
    from apps.payments.models import SyriatelCashTransaction
    from apps.payments.syriatel_cash import SyriatelCashClient, SyriatelCashError
    from apps.payments.views_syriatel import _expire_syriatel_tx_if_needed

    try:
        payload = _json.loads(request.body.decode("utf-8") or "{}") if request.body else request.POST
    except Exception:
        payload = request.POST

    tx_id = str(payload.get("transaction_id") or payload.get("transactionID") or "").strip()
    phone = str(payload.get("phone") or payload.get("customerMSISDN") or "").strip()

    tx = SyriatelCashTransaction.objects.filter(transaction_id=tx_id, user=user).first()
    if not tx:
        return JsonResponse({"status": "error", "message": "العملية غير موجودة أو غير صالحة"}, status=404)

    is_expired, remaining_sec = _expire_syriatel_tx_if_needed(tx)
    if is_expired:
        return JsonResponse({"status": "error", "expired": True, "message": "انتهت مهلة العملية (10 دقائق)، يرجى إنشاء عملية جديدة."}, status=400)

    client = SyriatelCashClient(tx.config)
    try:
        client.payment_request(tx, customer_msisdn=phone)
        tx.refresh_from_db()
        _, rem_sec = _expire_syriatel_tx_if_needed(tx)
        return JsonResponse({
            "status": "success",
            "message": "تم إرسال رمز التحقق برسالة نصية إلى رقم هاتفك.",
            "transaction_id": tx.transaction_id,
            "customer_msisdn": tx.customer_msisdn,
            "remaining_seconds": rem_sec,
        })
    except SyriatelCashError as exc:
        tx.refresh_from_db()
        return JsonResponse({
            "status": "error",
            "delivery_uncertain": tx.delivery_uncertain,
            "message": str(exc),
        }, status=400)
    except Exception as exc:
        logger.exception("Native Syriatel request error: %s", exc)
        return JsonResponse({"status": "error", "message": "تعذر الاتصال ببوابة سيريتل كاش حالياً، حاول مجدداً."}, status=500)


@csrf_exempt
def api_app_syriatel_confirm(request):
    """
    Native Android endpoint for Syriatel Cash Step 3 (`paymentConfirmation`).
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً"}, status=401)

    import json as _json
    from apps.payments.models import SyriatelCashTransaction
    from apps.payments.syriatel_cash import SyriatelCashClient, SyriatelCashError
    from apps.payments.views_syriatel import _expire_syriatel_tx_if_needed
    from apps.wallets.services import get_or_create_wallet

    try:
        payload = _json.loads(request.body.decode("utf-8") or "{}") if request.body else request.POST
    except Exception:
        payload = request.POST

    tx_id = str(payload.get("transaction_id") or payload.get("transactionID") or "").strip()
    otp_code = str(payload.get("OTP") or payload.get("otp") or payload.get("code") or "").strip()

    tx = SyriatelCashTransaction.objects.filter(transaction_id=tx_id, user=user).first()
    if not tx:
        return JsonResponse({"status": "error", "message": "العملية غير موجودة أو غير صالحة"}, status=404)

    is_expired, _ = _expire_syriatel_tx_if_needed(tx)
    if is_expired:
        return JsonResponse({"status": "error", "expired": True, "message": "انتهت مهلة العملية (10 دقائق) وتم إغلاقها تلقائياً."}, status=400)

    client = SyriatelCashClient(tx.config)
    try:
        updated_tx, _ = client.payment_confirmation(tx, otp_code=otp_code)
        req_store = getattr(request, "store", None)
        syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)
        wallet = get_or_create_wallet(user)
        bal_data = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)

        order_id = str(updated_tx.order_id) if updated_tx.order_id else ""
        order_number = updated_tx.order.number if updated_tx.order else ""
        fulfillment_items = {}
        if updated_tx.order:
            try:
                updated_tx.order.refresh_from_db()
                from apps.site.templatetags.site_tags import clean_fulfillment_items
                fulfillment_items = dict(clean_fulfillment_items(updated_tx.order.fulfillment_data))
            except Exception:
                pass

        resp = {
            "status": "success",
            "is_paid": updated_tx.is_paid,
            "message": "تم تأكيد الدفع عبر سيريتل كاش بنجاح!",
            "transaction_id": updated_tx.transaction_id,
            "order_id": order_id,
            "order_number": order_number,
            "fulfillment": fulfillment_items,
        }
        resp.update(bal_data)
        return JsonResponse(resp)
    except SyriatelCashError as exc:
        tx.refresh_from_db()
        return JsonResponse({
            "status": "error",
            "otp_tries_remaining": tx.otp_tries_remaining,
            "delivery_uncertain": tx.delivery_uncertain,
            "message": str(exc),
        }, status=400)
    except Exception as exc:
        logger.exception("Native Syriatel confirm error: %s", exc)
        return JsonResponse({"status": "error", "message": "تعذر تأكيد رمز التحقق حالياً، حاول مجدداً."}, status=500)


@csrf_exempt
def api_app_syriatel_resend_otp(request):
    """
    Native Android endpoint for Syriatel Cash Step 4 (`resendOTP`).
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً"}, status=401)

    import json as _json
    from apps.payments.models import SyriatelCashTransaction
    from apps.payments.syriatel_cash import SyriatelCashClient, SyriatelCashError
    from apps.payments.views_syriatel import _expire_syriatel_tx_if_needed

    try:
        payload = _json.loads(request.body.decode("utf-8") or "{}") if request.body else request.POST
    except Exception:
        payload = request.POST

    tx_id = str(payload.get("transaction_id") or payload.get("transactionID") or "").strip()
    tx = SyriatelCashTransaction.objects.filter(transaction_id=tx_id, user=user).first()
    if not tx:
        return JsonResponse({"status": "error", "message": "العملية غير موجودة أو غير صالحة"}, status=404)

    is_expired, rem_sec = _expire_syriatel_tx_if_needed(tx)
    if is_expired:
        return JsonResponse({"status": "error", "expired": True, "message": "انتهت مهلة العملية ولا يمكن إعادة إرسال الرمز."}, status=400)

    client = SyriatelCashClient(tx.config)
    try:
        client.resend_otp(tx)
        tx.refresh_from_db()
        return JsonResponse({
            "status": "success",
            "message": "تمت إعادة إرسال رمز التحقق بنجاح.",
            "transaction_id": tx.transaction_id,
            "resend_count": tx.resend_count,
            "remaining_seconds": rem_sec,
        })
    except SyriatelCashError as exc:
        return JsonResponse({"status": "error", "message": str(exc)}, status=400)
    except Exception as exc:
        logger.exception("Native Syriatel resendOTP error: %s", exc)
        return JsonResponse({"status": "error", "message": "تعذر إعادة إرسال رمز التحقق حالياً."}, status=500)


@csrf_exempt
def api_app_create_order(request):
    """
    Native Android App direct purchase endpoint.
    Supports instant wallet purchase as well as direct gateway checkout (ShamCash / MTN Cash Mobile / Syriatel Cash / Paymera),
    dynamic customer_inputs (form_schema), and multi-item native cart checkout.
    Hardened against unhandled 500 errors: always returns structured JSON.
    """
    try:
        return _api_app_create_order_impl(request)
    except Exception as exc:
        logger.exception("Unhandled error in api_app_create_order: %s", exc)
        return JsonResponse(
            {
                "status": "error",
                "message": "حدث خطأ غير متوقع أثناء تنفيذ الطلب، يرجى التحقق من بيانات المنتج والرصيد والمحاولة مجدداً.",
            },
            status=400,
        )


def _api_app_create_order_impl(request):
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({
            "status": "error",
            "requires_auth": True,
            "message": "يرجى تسجيل الدخول أولاً لإتمام الشراء",
        }, status=401)

    import json as _json
    import uuid as _uuid
    from decimal import Decimal
    from apps.accounts.models import KYCSettings
    from apps.common.models import SiteMaintenanceMode
    from apps.common.tenant_utils import bypass_tenant_filter
    from apps.orders.services import (
        create_order,
        create_multi_item_wallet_order,
        create_pending_gateway_order,
        create_pending_gateway_cart_order,
        resolve_variant_provider_and_product,
        mark_variant_unavailable,
    )
    from apps.orders.syria_shipping import compute_delivery_shipping_details
    from apps.payments.models import PaymentGatewayIntegration
    from apps.payments.gateways import gateway_for, PaymentGatewayError
    from apps.wallets.services import get_or_create_wallet

    _maint = SiteMaintenanceMode.get_settings()
    if not _maint.purchases_enabled:
        return JsonResponse({
            "status": "error",
            "message": f"خدمة الشراء موقوفة مؤقتاً. {_maint.maintenance_message}",
        }, status=400)

    try:
        if request.content_type and "application/json" in request.content_type:
            payload = _json.loads(request.body.decode("utf-8") or "{}")
        else:
            payload = request.POST
    except Exception:
        payload = request.POST

    payment_method = str(payload.get("payment_method", "wallet")).strip().lower() or "wallet"
    idem_key = str(request.headers.get("X-Idempotency-Key") or payload.get("idempotency_key") or "").strip()
    if idem_key:
        from django.core.cache import cache
        lock_k = f"app_ord_idem_{user.id}_{idem_key[:64]}"
        if not cache.add(lock_k, "1", timeout=45):
            return JsonResponse({"status": "error", "message": "جاري تنفيذ طلبك بالفعل، يرجى الانتظار لثوانٍ وعدم تكرار الضغط."}, status=429)
    gateway_curr = str(payload.get("currency_code") or payload.get("gateway_currency") or "SYP").strip().upper()
    if gateway_curr not in ("USD", "SYP"):
        gateway_curr = "SYP"
    coupon_code = str(payload.get("coupon_code") or "").strip() or None

    req_store = getattr(request, "store", None)
    syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)

    # Resolve optional Coupon object cleanly so order service never sees raw string
    coupon_obj = None
    if coupon_code:
        try:
            from apps.orders.models import Coupon as _Coupon
            store_filter_c = {"store": req_store} if req_store else {"store__isnull": True}
            coupon_obj = _Coupon.all_objects.filter(code__iexact=coupon_code, is_active=True, **store_filter_c).first()
            if not coupon_obj and not req_store:
                coupon_obj = _Coupon.all_objects.filter(code__iexact=coupon_code, is_active=True).first()
        except Exception:
            coupon_obj = None

    # Structured Syrian Governorate & Area Delivery Address + Recipient/Delegate/Alt Phone
    shipping_name = str(payload.get("shipping_name", "")).strip() or getattr(user, "display_name", "") or user.username or "عميل رقميات"
    shipping_delegate = str(payload.get("shipping_delegate_name", "")).strip()
    shipping_phone = str(payload.get("shipping_phone", "")).strip() or getattr(user, "phone_number", "") or getattr(user, "phone", "") or ""
    shipping_alt_phone = str(payload.get("shipping_alt_phone", "")).strip()
    ship_gov = str(payload.get("shipping_governorate", "")).strip()
    ship_area = str(payload.get("shipping_area", "")).strip()
    ship_street = str(payload.get("shipping_street", "")).strip()
    ship_building = str(payload.get("shipping_building", "")).strip()
    ship_floor = str(payload.get("shipping_floor", "")).strip()
    ship_notes = str(payload.get("shipping_notes", "")).strip()
    ship_lat_raw = str(payload.get("shipping_lat", "")).strip()
    ship_lng_raw = str(payload.get("shipping_lng", "")).strip()
    ship_map_url = str(payload.get("shipping_map_url", "")).strip()
    if not ship_map_url and ship_lat_raw and ship_lng_raw:
        try:
            lat_f = float(ship_lat_raw)
            lng_f = float(ship_lng_raw)
            if -90 <= lat_f <= 90 and -180 <= lng_f <= 180 and (lat_f != 0.0 or lng_f != 0.0):
                ship_map_url = f"https://www.google.com/maps?q={lat_f:.6f},{lng_f:.6f}"
        except ValueError:
            pass

    if not ship_gov or not ship_area or not ship_map_url:
        return JsonResponse({
            "status": "error",
            "message": "تحديد المحافظة والمنطقة ومشاركة موقعك الدقيق على خرائط Google إجباري لإتمام الطلب وتسهيل وصول المندوب إليك.",
        }, status=400)

    shipping_fee_usd = Decimal("0.00")
    canonical_gov = ship_gov
    shipping_eta = ""
    is_free_shipping = False
    shipping_fee_source = "governorate"
    if ship_gov:
        try:
            saved_shipping_overrides = KYCSettings.get_settings().governorate_shipping_fees
            shipping_fee_usd, canonical_gov, is_free_shipping, shipping_eta, shipping_fee_source = compute_delivery_shipping_details(
                ship_gov, saved_overrides=saved_shipping_overrides, area_raw=ship_area
            )
        except ValueError as ship_err:
            return JsonResponse({"status": "error", "message": str(ship_err)}, status=400)
        except Exception:
            shipping_fee_usd = Decimal("0.00")

    addr_parts = ["سوريا"]
    if canonical_gov:
        addr_parts.append(canonical_gov)
    if ship_area:
        addr_parts.append(ship_area)
    if ship_street:
        addr_parts.append(ship_street)
    if ship_building:
        addr_parts.append(f"البناء: {ship_building}")
    if ship_floor:
        addr_parts.append(f"الطابق/المنزل: {ship_floor}")
    if ship_notes:
        addr_parts.append(f"ملاحظات: {ship_notes}")
    raw_shipping_addr = str(payload.get("shipping_address", "")).strip()
    if raw_shipping_addr and raw_shipping_addr not in addr_parts:
        addr_parts.append(raw_shipping_addr)
    shipping_address = " — ".join(addr_parts)

    shipping_meta = {}
    if shipping_delegate:
        shipping_meta["shipping_delegate_name"] = shipping_delegate
    if shipping_alt_phone:
        shipping_meta["shipping_alt_phone"] = shipping_alt_phone
    if canonical_gov:
        shipping_meta["shipping_governorate"] = canonical_gov
    if ship_area:
        shipping_meta["shipping_area"] = ship_area
    if ship_street:
        shipping_meta["shipping_street"] = ship_street
    if ship_building:
        shipping_meta["shipping_building"] = ship_building
    if ship_floor:
        shipping_meta["shipping_floor"] = ship_floor
    if ship_notes:
        shipping_meta["shipping_notes"] = ship_notes
    if ship_lat_raw and ship_lng_raw:
        shipping_meta["shipping_lat"] = ship_lat_raw
        shipping_meta["shipping_lng"] = ship_lng_raw
    if ship_map_url:
        shipping_meta["shipping_map_url"] = ship_map_url
    if shipping_eta:
        shipping_meta["shipping_eta"] = shipping_eta
    shipping_meta["shipping_fee_usd"] = float(shipping_fee_usd)
    shipping_meta["shipping_is_free"] = bool(is_free_shipping)
    shipping_meta["shipping_fee_source"] = shipping_fee_source

    def _safe_uuid(val):
        try:
            return _uuid.UUID(str(val).strip())
        except Exception:
            return None

    def _resolve_selected_gateway(method_key):
        gw_prov = None
        if method_key in ("shamcash", "sham_cash", "direct_sham_cash"):
            gw_prov = PaymentGatewayIntegration.Provider.SHAM_CASH
        elif method_key in ("paymera", "direct_paymera"):
            gw_prov = PaymentGatewayIntegration.Provider.PAYMERA
        elif method_key in ("mtn_pay", "mtn", "direct_mtn_pay", "cash_mobile"):
            gw_prov = PaymentGatewayIntegration.Provider.MTN_PAY
        elif method_key in ("syriatel_cash", "syriatel", "direct_syriatel_cash"):
            gw_prov = PaymentGatewayIntegration.Provider.SYRIATEL_CASH
        gw_obj = None
        if gw_prov:
            gw_f = {"store": req_store} if req_store else {"store__isnull": True}
            with bypass_tenant_filter():
                gw_obj = PaymentGatewayIntegration.all_objects.filter(
                    provider=gw_prov, is_active=True, **gw_f
                ).first()
                if not gw_obj and not req_store:
                    gw_obj = PaymentGatewayIntegration.all_objects.filter(
                        provider=gw_prov, is_active=True
                    ).first()
        return gw_prov, gw_obj

    def _gateway_response_for_order(order, gw_prov, selected_gw):
        gw_instance = gateway_for(selected_gw if selected_gw else gw_prov)
        gw_res = gw_instance.create_order_payment(order, request=request)
        raw_pay_url = gw_res.get("url") or gw_res.get("paymentUrl") or ""
        payment_url = _resolve_abs_app_url(request, raw_pay_url) if raw_pay_url else ""

        if gw_prov == PaymentGatewayIntegration.Provider.MTN_PAY:
            inv_num = gw_res.get("invoice_number") or (order.metadata or {}).get("mtn_invoice_number")
            syp_amt = (order.metadata or {}).get("syp_amount") or round(float(order.total_amount) * syp_buy_rate)
            fee_syp, total_syp, eq_str = _compute_mtn_fee_equation(syp_amt)
            return JsonResponse({
                "status": "success",
                "payment_mode": "mtn_native",
                "provider": "mtn_pay",
                "order_id": str(order.id),
                "order_number": str(order.number),
                "mtn_invoice_number": int(inv_num) if inv_num else 0,
                "syp_amount": float(syp_amt),
                "mtn_fee_syp": fee_syp,
                "mtn_total_syp": total_syp,
                "mtn_equation": eq_str,
                "saved_mtn_phones": _get_saved_mtn_phones_for_user(user),
                "payment_url": payment_url,
                "message": "تم تجهيز فاتورة كاش موبايل، أدخل رقم هاتف MTN لإرسال رمز التأكيد.",
            })

        if gw_prov == PaymentGatewayIntegration.Provider.SYRIATEL_CASH:
            from apps.payments.views_syriatel import get_saved_syriatel_phones_for_user
            tx_id = gw_res.get("transaction_id") or (order.metadata or {}).get("syriatel_transaction_id") or ""
            syp_amt = (order.metadata or {}).get("syp_amount") or round(float(order.total_amount) * syp_buy_rate)
            return JsonResponse({
                "status": "success",
                "payment_mode": "syriatel_native",
                "provider": "syriatel_cash",
                "order_id": str(order.id),
                "order_number": str(order.number),
                "transaction_id": str(tx_id),
                "syp_amount": float(syp_amt),
                "saved_syriatel_phones": get_saved_syriatel_phones_for_user(user),
                "payment_url": payment_url,
                "message": "تم تجهيز عملية سيريتل كاش، أدخل رقم سيريتل كاش لإرسال رمز التأكيد (OTP).",
            })

        if not payment_url:
            raise PaymentGatewayError("لم يتم استلام رابط الدفع من بوابة الدفع.")

        return JsonResponse({
            "status": "success",
            "payment_mode": "gateway",
            "provider": gw_prov,
            "order_id": str(order.id),
            "order_number": str(order.number),
            "payment_url": payment_url,
            "message": "تم تجهيز رابط الدفع بنجاح",
        })

    # Multi-item Native Cart Checkout support (Wallet & Direct Electronic Gateways)
    cart_items_raw = payload.get("cart_items")
    if isinstance(cart_items_raw, list) and len(cart_items_raw) > 1:
        items_data = []
        total_needed = Decimal("0.00")
        for ci in cart_items_raw:
            if not isinstance(ci, dict):
                continue
            p_uid = _safe_uuid(ci.get("product_id"))
            if not p_uid:
                continue
            prod_i = Product.all_objects.filter(pk=p_uid, is_active=True, is_publicly_visible=True).prefetch_related("variants").first()
            if not prod_i or prod_i.is_out_of_stock:
                continue
            v_uid = _safe_uuid(ci.get("variant_id"))
            var_i = ProductVariant.all_objects.filter(id=v_uid, product=prod_i, is_active=True).first() if v_uid else prod_i.variants.filter(is_active=True).first()
            if not var_i:
                var_i = prod_i.variants.filter(is_active=True).first()
            if not var_i:
                p_price_i = getattr(prod_i, "base_price", None) or Decimal("0.00")
                var_i = ProductVariant.objects.create(
                    product=prod_i,
                    name=prod_i.name,
                    sku=f"AUTO-{str(prod_i.id)[:8]}-{_uuid.uuid4().hex[:6].upper()}",
                    price=p_price_i,
                    wholesale_price=p_price_i,
                    cost=prod_i.cost_price or Decimal("0.00"),
                    is_active=True,
                    metadata={"qty_type": "fixed", "qty_min": 1, "qty_max": 1},
                )
            qty_i = max(1, int(ci.get("quantity") or 1))
            u_price = var_i.get_price_for_user(user) if (user and user.is_authenticated) else var_i.price
            if not u_price or u_price <= Decimal("0.00"):
                u_price = Decimal(str(var_i.price or "0.00"))
            total_needed += Decimal(str(u_price)) * Decimal(qty_i)
            item_meta = {"client_platform": "app", "from_android_app": True}
            if ci.get("custom_input"):
                item_meta["note"] = str(ci.get("custom_input")).strip()
            items_data.append({
                "variant_id": var_i.id,
                "name": prod_i.name,
                "quantity": qty_i,
                "metadata": item_meta,
            })

        if not items_data:
            return JsonResponse({"status": "error", "message": "السلة فارغة أو المنتجات المختارة غير متوفرة حالياً"}, status=400)

        if payment_method in ("wallet", ""):
            if coupon_obj:
                try:
                    from apps.orders.services import validate_coupon as _validate_coupon
                    first_v = ProductVariant.all_objects.select_related("product").filter(id=items_data[0]["variant_id"]).first()
                    if first_v:
                        disc_c = _validate_coupon(coupon_obj, user, first_v, subtotal=total_needed)
                        total_needed = max(Decimal("0.00"), total_needed - disc_c)
                except Exception:
                    pass
            total_needed_with_ship = total_needed + shipping_fee_usd
            wallet = get_or_create_wallet(user)
            if wallet.available_balance < total_needed_with_ship:
                missing_usd = float(total_needed_with_ship - wallet.available_balance)
                missing_syp = round(missing_usd * syp_buy_rate)
                return JsonResponse({
                    "status": "error",
                    "insufficient_balance": True,
                    "message": f"رصيد محفظتك غير كافٍ لإتمام السلة. ينقصك {missing_syp:,.0f} ل.س. اشحن محفظتك أو اختر إحدى بوابات الدفع المباشرة.",
                }, status=400)
            try:
                base_meta = {"client_platform": "app", "from_android_app": True, **shipping_meta}
                order = create_multi_item_wallet_order(
                    customer=user,
                    items_data=items_data,
                    coupon=coupon_obj,
                    metadata=base_meta,
                    shipping_name=shipping_name,
                    shipping_phone=shipping_phone,
                    shipping_address=shipping_address,
                    shipping_fee=shipping_fee_usd,
                )
                wallet.refresh_from_db()
                bal_data = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)
                from apps.site.templatetags.site_tags import clean_fulfillment_items
                ff_clean = dict(clean_fulfillment_items(order.fulfillment_data))
                resp = {
                    "status": "success",
                    "payment_mode": "wallet",
                    "order_id": str(order.id),
                    "order_number": str(order.number),
                    "order_status": order.status,
                    "status_display": order.get_status_display(),
                    "shipping_fee_usd": float(shipping_fee_usd),
                    "fulfillment": ff_clean,
                    "message": f"تم تأكيد طلب السلة بنجاح! رقم الطلب #{order.number}",
                }
                resp.update(bal_data)
                return JsonResponse(resp)
            except Exception as exc:
                logger.exception("App multi-item wallet cart order error: %s", exc)
                return JsonResponse({"status": "error", "message": str(exc) or "تعذر إتمام طلب السلة"}, status=400)
        else:
            gw_provider, selected_gateway = _resolve_selected_gateway(payment_method)
            if not selected_gateway:
                return JsonResponse({"status": "error", "message": "بوابة الدفع المحددة غير مفعلة لهذا المتجر"}, status=400)
            if selected_gateway.is_temporarily_unavailable:
                return JsonResponse({"status": "error", "message": selected_gateway.unavailable_message}, status=400)
            try:
                cart_meta = {
                    "client_platform": "app",
                    "from_android_app": True,
                    "gateway_currency": gateway_curr,
                    "selected_currency": gateway_curr,
                    **shipping_meta,
                }
                order = create_pending_gateway_cart_order(
                    customer=user,
                    cart_items=items_data,
                    shipping_name=shipping_name,
                    shipping_phone=shipping_phone,
                    shipping_address=shipping_address,
                    gateway_code=selected_gateway.provider,
                    gateway_currency=gateway_curr,
                    metadata=cart_meta,
                    shipping_fee=shipping_fee_usd,
                )
                return _gateway_response_for_order(order, gw_provider, selected_gateway)
            except Exception as exc:
                logger.exception("App multi-item gateway cart order error: %s", exc)
                return JsonResponse({"status": "error", "message": str(exc) or "تعذر إنشاء طلب السلة الإلكتروني"}, status=400)

    product_id = str(payload.get("product_id", "")).strip()
    variant_id = str(payload.get("variant_id", "")).strip()
    if not product_id and isinstance(cart_items_raw, list) and len(cart_items_raw) == 1 and isinstance(cart_items_raw[0], dict):
        product_id = str(cart_items_raw[0].get("product_id", "")).strip()
        variant_id = str(cart_items_raw[0].get("variant_id", "")).strip()
        payload = dict(payload)
        payload["quantity"] = cart_items_raw[0].get("quantity", 1)
        if cart_items_raw[0].get("custom_input") and not payload.get("custom_input"):
            payload["custom_input"] = cart_items_raw[0].get("custom_input")

    try:
        quantity = max(1, int(str(payload.get("quantity", "1")).strip() or "1"))
    except ValueError:
        quantity = 1

    if not product_id:
        return JsonResponse({"status": "error", "message": "معرف المنتج مطلوب"}, status=400)

    product = None
    try:
        uid = _uuid.UUID(product_id)
        product = Product.objects.filter(pk=uid, is_active=True, is_publicly_visible=True).prefetch_related("variants").first()
        if not product:
            product = Product.all_objects.filter(pk=uid, is_active=True, is_publicly_visible=True).prefetch_related("variants").first()
    except Exception:
        pass

    if not product:
        return JsonResponse({"status": "error", "message": "المنتج غير موجود أو غير متاح حالياً"}, status=404)
    if product.is_out_of_stock:
        return JsonResponse({"status": "error", "message": "هذا المنتج غير متوفر في المخزون حالياً"}, status=400)

    variant = None
    v_uid_single = _safe_uuid(variant_id)
    if v_uid_single:
        try:
            variant = ProductVariant.all_objects.filter(id=v_uid_single, product=product).first()
        except Exception:
            variant = None
    if not variant:
        variant = product.variants.filter(is_active=True).first() or product.variants.first()
    if not variant:
        p_price = getattr(product, "base_price", None) or Decimal("0.00")
        unique_auto_sku = f"AUTO-{str(product.id)[:8]}-{_uuid.uuid4().hex[:6].upper()}"
        variant = ProductVariant.objects.create(
            product=product,
            name=product.name,
            sku=unique_auto_sku,
            price=p_price,
            wholesale_price=p_price,
            cost=product.cost_price or Decimal("0.00"),
            is_active=True,
            metadata={"qty_type": "fixed", "qty_min": 1, "qty_max": 1},
        )

    if not variant.is_active or variant.is_temporarily_disabled:
        return JsonResponse({"status": "error", "message": "هذه الباقة غير متوفرة حالياً لدى المزود"}, status=400)

    try:
        prov_prod, _ = resolve_variant_provider_and_product(variant)
    except Exception as _prov_exc:
        logger.warning("resolve_variant_provider_and_product warning: %s", _prov_exc)
        prov_prod = None
    if prov_prod and (not prov_prod.is_active or not prov_prod.local_is_active):
        mark_variant_unavailable(variant, reason="Provider product is inactive", provider_product=prov_prod)
        return JsonResponse({"status": "error", "message": "هذا المنتج غير متوفر حالياً في المخزون"}, status=400)

    metadata = {"client_platform": "app", "from_android_app": True, **shipping_meta}
    raw_inputs = payload.get("customer_inputs")
    if isinstance(raw_inputs, dict):
        for k, v in raw_inputs.items():
            if v is not None and str(v).strip():
                metadata[str(k)] = str(v).strip()

    custom_input = str(payload.get("custom_input", "")).strip()
    if custom_input:
        schema_fields = []
        if isinstance(getattr(product, "form_schema", None), dict):
            schema_fields = product.form_schema.get("fields") or []
        if schema_fields and isinstance(schema_fields[0], dict):
            f_key = schema_fields[0].get("name") or schema_fields[0].get("id") or schema_fields[0].get("label")
            if f_key:
                metadata.setdefault(str(f_key), custom_input)
        metadata.setdefault("note", custom_input)

    # Validate required form_schema fields if present
    if isinstance(getattr(product, "form_schema", None), dict):
        for f in (product.form_schema.get("fields") or []):
            if isinstance(f, dict) and f.get("required"):
                f_key = str(f.get("name") or f.get("id") or f.get("label") or "").strip()
                f_lbl = str(f.get("label") or f_key or "البيانات المطلوبة").strip()
                if f_key and not str(metadata.get(f_key, "")).strip():
                    return JsonResponse({"status": "error", "message": f"يرجى إدخال الحقل المطلوب: {f_lbl}"}, status=400)

    base_unit_price = Decimal(str(variant.price)) if (variant.price and variant.price > Decimal("0.00")) else variant.get_price_for_user(user)
    total_price = (base_unit_price * Decimal(quantity)) + shipping_fee_usd

    is_direct_gateway = payment_method not in ("wallet", "")
    if is_direct_gateway:
        gw_provider, selected_gateway = _resolve_selected_gateway(payment_method)
        if not selected_gateway:
            return JsonResponse({"status": "error", "message": "بوابة الدفع المحددة غير مفعلة لهذا المتجر"}, status=400)
        if selected_gateway.is_temporarily_unavailable:
            return JsonResponse({"status": "error", "message": selected_gateway.unavailable_message}, status=400)

        try:
            order_metadata = dict(metadata)
            order_metadata["gateway_currency"] = gateway_curr
            order_metadata["selected_currency"] = gateway_curr
            order_metadata["currency_places"] = 2
            order_metadata["displayed_unit_price"] = str(base_unit_price)

            order = create_pending_gateway_order(
                customer=user,
                variant_id=variant.id,
                quantity=quantity,
                coupon=coupon_obj,
                fulfillment_data={},
                metadata=order_metadata,
                shipping_name=shipping_name,
                shipping_phone=shipping_phone,
                shipping_address=shipping_address,
                gateway_code=selected_gateway.provider if selected_gateway else gw_provider,
                exact_unit_price=base_unit_price,
                shipping_fee=shipping_fee_usd,
            )
            return _gateway_response_for_order(order, gw_provider, selected_gateway)
        except Exception as exc:
            logger.exception("App gateway order error: %s", exc)
            return JsonResponse({"status": "error", "message": str(exc) or "تعذر إنشاء طلب الدفع الإلكتروني"}, status=400)

    # Instant Wallet Checkout
    wallet = get_or_create_wallet(user)
    if wallet.available_balance < total_price:
        missing_amount = total_price - wallet.available_balance
        missing_usd = float(missing_amount)
        if wallet.currency and wallet.currency.code != "USD":
            try:
                missing_usd = float(wallet.currency.to_base(missing_amount, "deposit"))
            except Exception:
                pass
        missing_syp = round(missing_usd * syp_buy_rate)
        return JsonResponse({
            "status": "error",
            "insufficient_balance": True,
            "message": f"رصيد محفظتك غير كافٍ. تحتاج إلى {missing_syp:,.0f} ل.س إضافية، أو يمكنك الشراء مباشرة عبر البوابات المعتمدة.",
        }, status=400)

    try:
        order = create_order(
            customer=user,
            variant_id=variant.id,
            quantity=quantity,
            coupon=coupon_obj,
            fulfillment_data={},
            metadata=metadata,
            shipping_name=shipping_name,
            shipping_phone=shipping_phone,
            shipping_address=shipping_address,
            shipping_fee=shipping_fee_usd,
        )
        wallet.refresh_from_db()
        bal_data = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)
        from apps.site.templatetags.site_tags import clean_fulfillment_items
        ff_clean = dict(clean_fulfillment_items(order.fulfillment_data))
        resp = {
            "status": "success",
            "payment_mode": "wallet",
            "order_id": str(order.id),
            "order_number": str(order.number),
            "order_status": order.status,
            "status_display": order.get_status_display(),
            "shipping_fee_usd": float(shipping_fee_usd),
            "fulfillment": ff_clean,
            "message": f"تم تأكيد طلبك بنجاح! رقم الطلب #{order.number}",
        }
        resp.update(bal_data)
        return JsonResponse(resp)
    except Exception as exc:
        logger.exception("App wallet order error: %s", exc)
        return JsonResponse({"status": "error", "message": str(exc) or "تعذر إتمام الطلب"}, status=400)


def api_app_orders_list(request):
    """
    Returns authenticated user's orders list for the Native Android Orders Tab,
    including live provider status sync, product thumbnails, USD & SYP amounts,
    and copyable digital fulfillment keys/PINs.
    """
    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "ok", "is_authenticated": False, "orders": []})

    from apps.site.templatetags.site_tags import clean_fulfillment_items

    req_store = getattr(request, "store", None)
    syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)
    store_filter = {"store": req_store} if req_store else {"store__isnull": True}

    qs = (
        Order.all_objects.filter(customer=user, **store_filter)
        .prefetch_related("items__variant__product")
        .order_by("-created_at")[:40]
    )

    from datetime import timedelta
    recent_sync_cutoff = timezone.now() - timedelta(minutes=30)
    orders_out = []
    for o in qs:
        # Only reconcile very recent pending ShamCash orders (<= 30m) so list loading stays <50ms
        if o.status == Order.Status.PENDING and o.created_at and o.created_at >= recent_sync_cutoff and isinstance(o.metadata, dict):
            gw_prov = (o.metadata.get("payment_provider") or o.metadata.get("payment_gateway") or "").lower()
            if gw_prov in ("sham_cash", "shamcash"):
                try:
                    from apps.payments.views_shamcash import reconcile_shamcash_order_if_overdue
                    reconcile_shamcash_order_if_overdue(o, force=False)
                    o.refresh_from_db()
                except Exception:
                    pass

        first_item = None
        items_summary = []
        total_qty = 0
        for it in o.items.all():
            if first_item is None:
                first_item = it
            total_qty += it.quantity
            v_name = it.variant.name if it.variant else ""
            p_name = it.variant.product.name if (it.variant and it.variant.product) else v_name
            lbl = f"{p_name} ({v_name})" if (p_name and v_name and p_name != v_name) else (p_name or v_name or "منتج رقميات")
            if it.quantity > 1:
                lbl = f"{lbl} ×{it.quantity}"
            items_summary.append(lbl)

        img_url = ""
        if first_item and first_item.variant and first_item.variant.product and first_item.variant.product.image:
            try:
                img_url = _resolve_abs_app_url(request, first_item.variant.product.image.url)
            except Exception:
                img_url = ""

        usd_amt = float(o.total_amount or 0)
        syp_amt = round(usd_amt * syp_buy_rate)
        if syp_curr:
            try:
                from decimal import Decimal
                syp_amt = float(syp_curr.from_base(Decimal(str(usd_amt)), "deposit"))
            except Exception:
                pass

        ff_dict = {}
        try:
            ff_dict = {str(k): str(v) for k, v in clean_fulfillment_items(o.fulfillment_data)}
        except Exception:
            pass

        cust_meta = []
        try:
            cust_meta = o.formatted_metadata() or []
        except Exception:
            pass

        meta = o.metadata if isinstance(o.metadata, dict) else {}
        pay_prov = (meta.get("payment_provider") or meta.get("payment_gateway") or "wallet").lower()
        pay_label_map = {
            "wallet": "محفظة رقميات",
            "sham_cash": "شام كاش",
            "shamcash": "شام كاش",
            "mtn_pay": "كاش موبايل",
            "syriatel_cash": "سيريتل كاش",
            "paymera": "بيميرا",
        }

        has_phys = bool(getattr(o, "has_physical_products", False))
        ship_eta_val = str(meta.get("shipping_eta") or "").strip()
        ship_gov_val = str(meta.get("shipping_governorate") or "").strip()
        ship_area_val = str(meta.get("shipping_area") or "").strip()
        ship_summary_parts = [p for p in ("سوريا" if (ship_gov_val or ship_area_val) else "", ship_gov_val, ship_area_val) if p]
        ship_summary = " — ".join(ship_summary_parts) if ship_summary_parts else (o.shipping_address or "")
        if ship_eta_val and ship_summary:
            ship_summary = f"{ship_summary} • {ship_eta_val}"
        elif ship_eta_val:
            ship_summary = ship_eta_val

        orders_out.append({
            "id": str(o.id),
            "number": str(o.number),
            "title": "، ".join(items_summary) if items_summary else f"طلب #{o.number}",
            "image_url": img_url,
            "quantity": max(1, total_qty),
            "total_usd": round(usd_amt, 2),
            "total_syp": round(syp_amt, 0),
            "status": o.status,
            "status_ar": o.get_status_display(),
            "is_paid": bool(o.is_paid),
            "can_cancel": bool(o.status == Order.Status.PENDING and not o.is_paid),
            "has_physical_products": has_phys,
            "shipping_summary": ship_summary,
            "shipping_map_url": str(meta.get("shipping_map_url") or "").strip(),
            "payment_method_ar": pay_label_map.get(pay_prov, pay_prov),
            "fulfillment": ff_dict,
            "customer_inputs": cust_meta,
            "created_at": timezone.localtime(o.created_at).strftime("%Y-%m-%d %H:%M") if o.created_at else "",
        })

    return JsonResponse({
        "status": "success",
        "is_authenticated": True,
        "syp_rate": syp_buy_rate,
        "orders": orders_out,
    })


@csrf_exempt
def api_app_order_action(request, pk):
    """Allows canceling an unpaid pending order or syncing status from inside the Native Android App."""
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "message": "غير مصرح"}, status=401)

    import json as _json
    try:
        payload = _json.loads(request.body.decode("utf-8") or "{}") if request.body else request.POST
    except Exception:
        payload = request.POST

    action = str(payload.get("action") or "").strip()
    order = Order.all_objects.filter(pk=pk, customer=user).first()
    if not order:
        return JsonResponse({"status": "error", "message": "الطلب غير موجود"}, status=404)

    if action == "cancel":
        if order.status == Order.Status.PENDING and not order.is_paid:
            order.status = Order.Status.CANCELLED
            order.admin_note = "تم إلغاء الطلب المعلق من قبل العميل عبر التطبيق."
            order.save(update_fields=["status", "admin_note", "updated_at"])
            OrderLog.objects.create(order=order, status=Order.Status.CANCELLED, note="إلغاء الطلب المعلق من التطبيق.", created_by=user)
            return JsonResponse({"status": "success", "message": "تم إلغاء الطلب بنجاح."})
        return JsonResponse({"status": "error", "message": "لا يمكن إلغاء هذا الطلب في حالته الحالية."}, status=400)

    if action == "sync":
        if order.status in (Order.Status.PROCESSING, Order.Status.PENDING):
            try:
                from apps.orders.sync_service import sync_single_order_status
                _, order, _ = sync_single_order_status(order, actor=None, note_prefix="تحديث من التطبيق")
            except Exception:
                pass
        return JsonResponse({
            "status": "success",
            "order_status": order.status,
            "status_ar": order.get_status_display(),
            "message": f"حالة الطلب الحالية: {order.get_status_display()}",
        })

    if action == "request_refund":
        if not order.is_paid or order.status in (Order.Status.CANCELLED, Order.Status.REFUNDED):
            return JsonResponse({"status": "error", "message": "لا يمكن تقديم طلب استرداد لهذا الطلب في حالته الحالية."}, status=400)
        reason = str(payload.get("reason") or "طلب استرداد من العميل عبر تطبيق رقميات").strip()[:300]
        meta = order.metadata if isinstance(order.metadata, dict) else {}
        if meta.get("refund_requested"):
            return JsonResponse({"status": "error", "message": "تم إرسال طلب استرداد لهذا الطلب مسبقاً وهو قيد المراجعة."}, status=400)
        meta["refund_requested"] = True
        meta["refund_reason"] = reason
        meta["refund_requested_at"] = timezone.now().isoformat()
        order.metadata = meta
        order.save(update_fields=["metadata", "updated_at"])
        OrderLog.objects.create(order=order, status=order.status, note=f"طلب استرداد من التطبيق: {reason}", created_by=user)
        try:
            from apps.notifications.services import notify_staff
            notify_staff(
                f"طلب استرداد للطلب #{order.number}",
                f"تقدم العميل {user.display_name} بطلب استرداد للطلب #{order.number}. السبب: {reason}",
                action_url=f"/control/orders/{order.id}/",
                store=order.store,
            )
        except Exception:
            pass
        return JsonResponse({
            "status": "success",
            "refund_requested": True,
            "message": "تم تسجيل طلب الاسترداد بنجاح وإرساله للإدارة للمراجعة.",
        })

    return JsonResponse({"status": "error", "message": "إجراء غير معروف"}, status=400)


@csrf_exempt
def api_app_native_login(request):
    """
    100% Native Android login endpoint (Email / Username / Phone + Password).
    Authenticates the user, establishes session cookies, and issues a persistent `app_auth_token`.
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    import json as _json
    try:
        payload = _json.loads(request.body.decode("utf-8") or "{}") if request.body else request.POST
    except Exception:
        payload = request.POST

    identifier = str(
        payload.get("identifier") or payload.get("email") or payload.get("username") or payload.get("phone") or ""
    ).strip()
    password = str(payload.get("password") or "")
    if not identifier or not password:
        return JsonResponse({"status": "error", "message": "يرجى إدخال البريد الإلكتروني أو اسم المستخدم أو الهاتف مع كلمة المرور."}, status=400)

    # Normalize Arabic-Indic digits if user typed phone with localized digits
    arabic_digits_map = str.maketrans("٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹", "01234567890123456789")
    norm_id = identifier.translate(arabic_digits_map).strip()

    active_store = getattr(request, "store", None)
    user = authenticate(request, username=norm_id, password=password)
    if not user:
        # Robust fallback lookup by email, username, or normalized Syrian phone
        from django.contrib.auth import get_user_model
        from django.db.models import Q
        from apps.common.tenant_utils import bypass_tenant_filter
        UModel = get_user_model()
        compact_phone = norm_id.replace(" ", "").replace("-", "")
        phone_variants = {compact_phone}
        if compact_phone.startswith("09") and len(compact_phone) == 10:
            phone_variants.add("+963" + compact_phone[1:])
            phone_variants.add("963" + compact_phone[1:])
        elif compact_phone.startswith("+963"):
            phone_variants.add("0" + compact_phone[4:])
        elif compact_phone.startswith("963") and len(compact_phone) >= 12:
            phone_variants.add("0" + compact_phone[3:])
            phone_variants.add("+" + compact_phone)

        with bypass_tenant_filter():
            store_q = Q(store=active_store) if active_store else Q(store__isnull=True)
            candidates = list(
                UModel.objects.filter(store_q).filter(
                    Q(email__iexact=norm_id)
                    | Q(username__iexact=norm_id)
                    | Q(phone__in=list(phone_variants))
                )[:5]
            )
            if not candidates and not active_store:
                candidates = list(
                    UModel.objects.filter(
                        Q(email__iexact=norm_id)
                        | Q(username__iexact=norm_id)
                        | Q(phone__in=list(phone_variants))
                    )[:5]
                )
        for cand in candidates:
            if cand.check_password(password):
                user = cand
                break

    if not user:
        return JsonResponse({"status": "error", "message": "بيانات تسجيل الدخول غير صحيحة، تحقق من البريد/الهاتف وكلمة المرور."}, status=401)
    if not user.is_active:
        return JsonResponse({"status": "error", "message": "هذا الحساب غير مفعل حالياً."}, status=403)

    if active_store is None and getattr(user, "store_id", None) is not None:
        from apps.common.tenant_utils import bypass_tenant_filter
        with bypass_tenant_filter():
            is_owner = user.owned_stores.exists()
        if not is_owner and not (user.is_superuser or user.is_staff or getattr(user, "role", None) in ("super_admin", "admin")):
            return JsonResponse({"status": "error", "message": "هذا الحساب مرتبط بمتجر فرعي."}, status=403)

    # Enforce mandatory Email OTP for unverified accounts or accounts with EMAIL login verification enabled
    required_methods = v3_get_required_methods(user, "login")
    if not getattr(user, "otp_exempt", False) and (not user.email_verified or "EMAIL" in required_methods):
        otp_purpose = OTPToken.Purpose.REGISTRATION if not user.email_verified else OTPToken.Purpose.LOGIN
        otp = v3_generate_otp(user, otp_purpose)
        v3_send_otp_email(user, otp)
        return JsonResponse({
            "status": "success",
            "requires_otp": True,
            "is_authenticated": False,
            "pending_uid": str(user.id),
            "email": user.email,
            "purpose": otp_purpose,
            "message": f"تم إرسال رمز التحقق المكون من 6 أرقام إلى بريدك الإلكتروني ({user.email}).",
        })

    user.backend = "apps.stores.auth_backend.TenantModelBackend"
    login(request, user, backend="apps.stores.auth_backend.TenantModelBackend")
    request.session["session_scope"] = str(active_store.pk) if active_store else "main"
    request.session["last_activity"] = timezone.now().timestamp()

    from apps.wallets.services import get_or_create_wallet
    syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(active_store)
    wallet = get_or_create_wallet(user)
    bal_data = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)
    is_admin = _is_app_admin(user, active_store)

    resp = {
        "status": "success",
        "is_authenticated": True,
        "app_auth_token": _issue_app_auth_token(user),
        "username": user.username,
        "email": getattr(user, "email", ""),
        "full_name": user.get_full_name() or getattr(user, "display_name", "") or user.username,
        "is_admin": is_admin,
        "can_manage_studio": is_admin,
        "message": "تم تسجيل الدخول بنجاح!",
    }
    resp.update(bal_data)
    return JsonResponse(resp)


@csrf_exempt
def api_app_native_logout(request):
    """Logs out the current session cleanly for the Native Android App."""
    from django.contrib.auth import logout as auth_logout
    try:
        auth_logout(request)
    except Exception:
        pass
    return JsonResponse({"status": "success", "message": "تم تسجيل الخروج بنجاح"})


@csrf_exempt
def api_app_redeem_recharge_card(request):
    """Redeems a Raqamiyat RechargeCard (`RC-...`) natively from the Android Wallet screen."""
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً لشحن البطاقة"}, status=401)

    import json as _json
    from django.db import transaction
    from apps.common.models import SiteFeatureFlag
    from apps.wallets.models import RechargeCard
    from apps.wallets.services import credit_wallet, WalletError, get_or_create_wallet

    req_store = getattr(request, "store", None)
    if not SiteFeatureFlag.is_feature_enabled("feature_recharge_cards", store=req_store):
        return JsonResponse({"status": "error", "message": "خدمة شحن البطاقات غير مفعلة حالياً."}, status=400)

    try:
        payload = _json.loads(request.body.decode("utf-8") or "{}") if request.body else request.POST
    except Exception:
        payload = request.POST

    code_input = str(payload.get("code") or payload.get("recharge_code") or "").strip().upper()
    if not code_input:
        return JsonResponse({"status": "error", "message": "يرجى إدخال رمز بطاقة الشحن."}, status=400)

    store_filter = {"store": req_store} if req_store else {"store__isnull": True}
    card = RechargeCard.all_objects.filter(code=code_input, **store_filter).first()
    if not card or card.status != RechargeCard.Status.ACTIVE:
        return JsonResponse({"status": "error", "message": "رمز الشحن غير صحيح أو تم استخدامه مسبقاً."}, status=400)

    try:
        with transaction.atomic():
            card = RechargeCard.all_objects.select_for_update().get(id=card.id)
            if card.status != RechargeCard.Status.ACTIVE:
                raise WalletError("البطاقة لم تعد صالحة للاستخدام.")
            wallet = get_or_create_wallet(user)
            credited_amount = card.amount
            if card.currency != wallet.currency:
                base_val = card.currency.to_base(card.amount, operation="deposit")
                credited_amount = wallet.currency.from_base(base_val, operation="deposit")

            credit_wallet(
                wallet_id=wallet.id,
                amount=credited_amount,
                reference=f"recharge:{card.id}",
                description=f"شحن بطاقة رصيد رقم {card.code}",
                created_by=user,
                metadata={
                    "source_amount": str(card.amount),
                    "source_currency": card.currency.code,
                    "recharge_card_code": card.code,
                },
                source="recharge_card",
                reason="شحن بطاقة رصيد",
            )
            card.status = RechargeCard.Status.REDEEMED
            card.redeemed_by = user
            card.redeemed_at = timezone.now()
            card.save()

        wallet.refresh_from_db()
        syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)
        bal_data = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)
        resp = {
            "status": "success",
            "message": f"تم شحن محفظتك بنجاح بقيمة {card.amount:.2f} {card.currency.code}!",
        }
        resp.update(bal_data)
        return JsonResponse(resp)
    except Exception as exc:
        return JsonResponse({"status": "error", "message": f"فشل شحن البطاقة: {exc}"}, status=400)


def api_offline_catalog(request):
    """
    Returns complete catalog data (with live SYP exchange rate, product form_schema,
    and active gateways) for ServiceWorker and Native Android App browsing.
    """
    import time
    from django.core.cache import cache

    store = getattr(request, "store", None)
    store_key = str(store.id) if store else "main"
    cache_key = f"api_offline_catalog_v4_{store_key}"
    cached_data = cache.get(cache_key)
    if cached_data and request.GET.get("nocache") != "1":
        return JsonResponse(cached_data, safe=False)

    _, syp_buy_rate, syp_sell_rate = _get_app_syp_currency_and_rates(store)

    if store:
        products_qs = Product.objects.filter(store=store, is_active=True, is_publicly_visible=True).select_related('category').prefetch_related('variants')
        categories_qs = Category.objects.filter(store=store, is_active=True, is_publicly_visible=True)
    else:
        products_qs = Product.objects.filter(store__isnull=True, is_active=True, is_publicly_visible=True).select_related('category').prefetch_related('variants')
        categories_qs = Category.objects.filter(store__isnull=True, is_active=True, is_publicly_visible=True)

    categories_list = []
    for cat in categories_qs:
        categories_list.append({
            "id": str(cat.id),
            "name": cat.name,
            "image": _resolve_abs_app_url(request, cat.image.url) if cat.image else None,
            "product_type": getattr(cat, "product_type", "physical")
        })

    products_list = []
    for p in products_qs:
        variants_list = []
        first_sku = str(p.id)[:8].upper()
        for idx, v in enumerate(p.variants.all()):
            if not getattr(v, "is_active", True) or getattr(v, "is_temporarily_disabled", False):
                continue
            if idx == 0 and getattr(v, "sku", None):
                first_sku = v.sku
            variants_list.append({
                "id": str(v.id),
                "name": v.name,
                "sku": getattr(v, "sku", ""),
                "price": float(v.price) if v.price else 0.0,
                "price_syp": round(float(v.price) * syp_buy_rate, 0) if v.price else 0.0,
                "is_active": getattr(v, "is_active", True)
            })
        p_price = float(p.base_price) if p.base_price else (variants_list[0]["price"] if variants_list else 0.0)
        schema_fields = []
        if isinstance(getattr(p, "form_schema", None), dict) and isinstance(p.form_schema.get("fields"), list):
            for f in p.form_schema.get("fields"):
                if isinstance(f, dict):
                    schema_fields.append({
                        "name": str(f.get("name") or f.get("id") or f.get("label") or "note"),
                        "label": str(f.get("label") or f.get("name") or "البيانات المطلوبة"),
                        "type": str(f.get("type") or "text"),
                        "placeholder": str(f.get("placeholder") or ""),
                        "required": bool(f.get("required", False)),
                        "options": f.get("options") if isinstance(f.get("options"), list) else [],
                    })
        products_list.append({
            "id": str(p.id),
            "name": p.name,
            "code": first_sku,
            "description": p.description or "",
            "instructions": getattr(p, "instructions", "") or "",
            "category_id": str(p.category_id) if p.category_id else None,
            "category_name": p.category.name if p.category else "",
            "image": _resolve_abs_app_url(request, p.image.url) if p.image else None,
            "price": p_price,
            "price_syp": round(p_price * syp_buy_rate, 0),
            "product_type": getattr(p, "product_type", "physical"),
            "is_featured": getattr(p, "is_featured", False),
            "is_sale": getattr(p, "is_sale", False),
            "is_out_of_stock": getattr(p, "is_out_of_stock", False),
            "delivery_time_display": getattr(p, "delivery_time_display", "") or "شحن وتوصيل سريع",
            "form_fields": schema_fields,
            "variants": variants_list
        })

    gateways_summary = []
    try:
        gateways_summary = _build_app_gateways_payload(request, user=None)
    except Exception:
        pass

    data = {
        "version": "3.2.3",
        "timestamp": time.time(),
        "syp_rate": syp_buy_rate,
        "syp_buy_rate": syp_buy_rate,
        "syp_sell_rate": syp_sell_rate,
        "gateways": gateways_summary,
        "categories": categories_list,
        "products": products_list,
        "total_products": len(products_list)
    }
    cache.set(cache_key, data, 180)
    return JsonResponse(data, safe=False)


def download_android_apk(request):
    """
    Direct local-server download and landing page for the compiled Raqamiyat Android APK.
    Always serves the APK directly from the local site server (never redirects user to GitHub).
    Automatically refreshes cached APKs if stale or outdated (< 6 MB).
    """
    import os
    import time as _time
    import requests as http_requests
    from django.http import FileResponse, HttpResponse
    from django.conf import settings

    direct = request.GET.get("direct") == "1" or request.headers.get("accept", "").startswith("application/vnd.android.package-archive")
    apk_dir = os.path.join(settings.MEDIA_ROOT, "apk")
    local_apk_path = os.path.join(apk_dir, "Raqamiyat-1.0.0.apk")

    candidate_paths = [
        local_apk_path,
        os.path.join(settings.BASE_DIR, "media", "apk", "Raqamiyat-1.0.0.apk"),
        os.path.join(settings.BASE_DIR, "release_apk", "Raqamiyat-Release.apk"),
        os.path.join(settings.BASE_DIR, "release_apk", "Raqamiyat-v1.0.0.apk"),
        os.path.join(settings.BASE_DIR, "android", "app", "build", "outputs", "apk", "release", "app-release.apk"),
    ]
    found_path = next((p for p in candidate_paths if os.path.exists(p) and os.path.getsize(p) > 100000), None)

    needs_refresh = request.GET.get("refresh") == "1"
    if not found_path:
        needs_refresh = True
    else:
        try:
            fsize = os.path.getsize(found_path)
            fage = _time.time() - os.path.getmtime(found_path)
            if fsize < 6000000 or fage > 60:
                needs_refresh = True
        except Exception:
            needs_refresh = True

    if direct and needs_refresh:
        # Refresh locally on the site server instead of redirecting user to GitHub
        try:
            os.makedirs(apk_dir, exist_ok=True)
            primary_url = getattr(
                settings,
                "ANDROID_APK_UPSTREAM_URL",
                "https://github.com/RamiQassas/store/releases/download/v1.0.0-apk/Raqamiyat-v1.0.0.apk"
            )
            fallback_urls = [
                "https://github.com/RamiQassas/store/releases/download/v1.0.0-apk/Raqamiyat-Release.apk",
                primary_url,
            ]
            for upstream_url in fallback_urls:
                resp = http_requests.get(upstream_url, stream=True, timeout=30)
                if resp.status_code == 200:
                    tmp_path = local_apk_path + ".tmp"
                    with open(tmp_path, "wb") as f:
                        for chunk in resp.iter_content(chunk_size=65536):
                            if chunk:
                                f.write(chunk)
                    if os.path.exists(tmp_path) and os.path.getsize(tmp_path) > 100000:
                        os.replace(tmp_path, local_apk_path)
                        found_path = local_apk_path
                        break
        except Exception as exc:
            logger.warning("Failed to cache APK locally: %s", exc)

    if direct:
        if found_path and os.path.exists(found_path):
            response = FileResponse(
                open(found_path, "rb"),
                content_type="application/vnd.android.package-archive",
                as_attachment=True,
                filename="Raqamiyat-1.0.0.apk"
            )
            response["Content-Length"] = os.path.getsize(found_path)
            response["Cache-Control"] = "no-store"
            return response

        return HttpResponse(
            "ملف التطبيق قيد التجهيز على الخادم المحلي حالياً، يرجى المحاولة بعد قليل.",
            status=503,
            content_type="text/plain; charset=utf-8"
        )

    apk_size_mb = round(os.path.getsize(found_path) / (1024 * 1024), 1) if found_path else 15.0
    preview_products = []
    try:
        store = getattr(request, "store", None)
        qs = Product.all_objects.filter(is_active=True, is_publicly_visible=True)
        qs = qs.filter(store=store) if store else qs.filter(store__isnull=True)
        for p in qs.exclude(image="").exclude(image__isnull=True).order_by("-is_featured", "-created_at")[:4]:
            try:
                img_u = p.image.url if p.image else ""
            except Exception:
                img_u = ""
            preview_products.append({
                "name": p.name,
                "price": f"${float(p.base_price or 0):.2f}",
                "image_url": img_u,
            })
    except Exception:
        pass
    return render(request, "site/download_app.html", {
        "apk_available": bool(found_path),
        "apk_size_mb": apk_size_mb,
        "preview_products": preview_products,
    })


@admin_required
def control_feature_flags(request):
    """
    Feature Flags Control Center:
    Allows administrators and store owners to toggle individual features on/off.
    Supports instant AJAX switches and standard direct Form POST submissions.
    """
    from apps.common.models import SiteFeatureFlag
    store = getattr(request, "store", None)

    # Standard Feature definitions
    DEFAULT_FEATURES = [
        ("feature_p2p_transfers", "تحويل الرصيد والمحافظ (P2P)", "إتاحة إرسال وتحويل الرصيد بين حسابات المستخدمين ومحافظهم", "مالية ومحافظ"),
        ("feature_withdrawals", "سحب الأرباح والرصيد", "تمكين المستخدمين من تقديم طلبات سحب رصيد المحفظة إلى حساباتهم الخارجية", "مالية ومحافظ"),
        ("feature_deposits", "شحن الرصيد والإيداع", "إظهار خيارات شحن المحفظة والإيداع المالي عبر وسائل الدفع المعتمدة", "مالية ومحافظ"),
        ("feature_recharge_cards", "بطاقات رقميات وشحن الكود", "تفعيل نظام توليد واستبدال كروت الشحن الرقمية", "مالية ومحافظ"),
        ("feature_app_download", "تحميل تطبيق رقميات (Android)", "إظهار بنرات وروابط تحميل تطبيق الهاتف الذكي في الشريط العلوي والفوتر", "تطبيقات وتكامل"),
        ("feature_sub_stores", "دليل المتاجر الفرعية وSaaS", "إظهار دليل المتاجر المستقلة وإمكانية إنشاء متجر جديد على المنصة", "التجارة والـ SaaS"),
        ("feature_camera_studio", "استوديو تصوير المنتجات الذكي", "إتاحة استوديو الكاميرا وعزل الخلفيات البيضاء في لوحة التحكم", "أدوات التاجر"),
        ("feature_kyc_verification", "توثيق الهوية (KYC)", "إلزام أو إظهار توثيق الهويات الرسمية ورفع المستندات", "الأمان والامتثال"),
        ("feature_reviews_testimonials", "مراجعات وآراء العملاء", "عرض ونشر تقييمات العملاء ومراجعاتهم في المتجر", "المحتوى والتفاعل"),
        ("feature_product_suggestions", "صندوق مقترحات المنتجات", "السماح للعملاء بتقديم مقترحات لطلب خدمات جديدة", "المحتوى والتفاعل"),
        ("feature_live_support_chat", "الدعم المباشر والشات", "تفعيل زر ونظام المحادثة الفورية مع فريق الدعم", "خدمة العملاء"),
        ("feature_coupon_discounts", "كوبونات وقسائم الخصم", "إتاحة تطبيق أكواد الخصم الترويجية عند الدفع", "التسويق والمبيعات"),
    ]

    # Handle standard POST action if submitted via direct button/form
    if request.method == "POST":
        flag_id = request.POST.get("flag_id")
        action = request.POST.get("action")  # "enable", "disable", "toggle"
        flag = None
        if flag_id:
            flag = SiteFeatureFlag.all_objects.filter(id=flag_id, store=store).first()
        else:
            flag_key = request.POST.get("flag_key")
            if flag_key:
                flag = SiteFeatureFlag.all_objects.filter(key=flag_key, store=store).first()

        if flag:
            if action == "enable":
                flag.is_enabled = True
            elif action == "disable":
                flag.is_enabled = False
            elif action == "toggle":
                flag.is_enabled = not flag.is_enabled
            flag.save(update_fields=["is_enabled", "updated_at"])
            status_text = "تفعيل وإظهار" if flag.is_enabled else "إخفاء وتعطيل"
            messages.success(request, f"تم {status_text} ميزة ({flag.name}) بنجاح وتحديث المتجر فوراً.")
            return redirect("control_feature_flags")
        else:
            messages.error(request, "لم يتم العثور على الميزة المحددة.")
            return redirect("control_feature_flags")

    # Ensure all default flags exist in DB for this store and repair corrupted names
    flags_list = []
    for key, name, desc, cat in DEFAULT_FEATURES:
        flag, created = SiteFeatureFlag.all_objects.get_or_create(
            key=key,
            store=store,
            defaults={"name": name, "description": desc, "category": cat, "is_enabled": True}
        )
        if not created and (not flag.name or '' in flag.name or not flag.description or '' in flag.description):
            flag.name = name
            flag.description = desc
            flag.category = cat
            flag.save(update_fields=["name", "description", "category", "updated_at"])
        flags_list.append(flag)

    enabled_count = sum(1 for f in flags_list if f.is_enabled)
    disabled_count = len(flags_list) - enabled_count

    return render(request, "site/control_feature_flags.html", {
        "flags": flags_list,
        "is_tenant": bool(store),
        "total_count": len(flags_list),
        "enabled_count": enabled_count,
        "disabled_count": disabled_count,
    })


@admin_required
def control_feature_toggle_ajax(request):
    """AJAX handler to immediately flip a feature flag state."""
    from apps.common.models import SiteFeatureFlag
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "طلب غير صالح"}, status=400)

    import json
    try:
        data = json.loads(request.body)
    except Exception:
        data = request.POST

    flag_id = data.get("flag_id")
    flag_key = data.get("key") or data.get("flag_key")
    enabled = data.get("is_enabled")
    if enabled is None:
        enabled = data.get("enabled")
    
    if str(enabled).lower() in ("true", "1", "on"):
        is_enabled = True
    else:
        is_enabled = False

    store = getattr(request, "store", None)
    flag = None
    if flag_id:
        flag = SiteFeatureFlag.all_objects.filter(id=flag_id, store=store).first()
    elif flag_key:
        flag = SiteFeatureFlag.all_objects.filter(key=flag_key, store=store).first()

    if not flag:
        return JsonResponse({"status": "error", "message": "الميزة غير موجودة"}, status=404)

    flag.is_enabled = is_enabled
    flag.save(update_fields=["is_enabled", "updated_at"])

    status_str = "تفعيل وإظهار" if is_enabled else "إخفاء وتعطيل"
    return JsonResponse({
        "status": "success",
        "message": f"تم {status_str} ميزة ({flag.name}) بنجاح وتحديث المتجر فوراً.",
        "is_enabled": flag.is_enabled,
        "key": flag.key,
        "flag_id": flag.id
    })


@admin_required
def control_product_delete(request, pk):
    qs = Product.objects.all()
    if getattr(request, "store", None) and not request.user.is_superuser:
        qs = qs.filter(store=request.store)
    product = get_object_or_404(qs, pk=pk)
    product.delete()
    messages.success(request, "تم حذف المنتج بنجاح.")
    if getattr(request, "store", None):
        return redirect("merchant_products")
    return redirect("control_products_list")


@support_required
def control_gallery_delete_ajax(request, pk):
    item = get_object_or_404(ProductImage, pk=pk)
    store = getattr(request, "store", None)
    if store and item.product.store != store:
        return JsonResponse({"status": "error", "message": "غير مصرح"}, status=403)
    item.delete()
    return JsonResponse({"status": "success"})


@support_required
def control_gallery_reorder_ajax(request, pk):
    item = get_object_or_404(ProductImage, pk=pk)
    store = getattr(request, "store", None)
    if store and item.product.store != store:
        return JsonResponse({"status": "error", "message": "غير مصرح"}, status=403)
        
    direction = request.POST.get("direction", "down")
    
    # Get all gallery items for this product
    items = list(ProductImage.objects.filter(product=item.product).order_by("sort_order", "id"))
    
    # Ensure they have sequential and unique sort_order values before sorting
    has_duplicates_or_zeros = len(set(i.sort_order for i in items)) < len(items) or any(i.sort_order == 0 for i in items)
    if has_duplicates_or_zeros:
        for idx_seq, it in enumerate(items):
            it.sort_order = idx_seq
            it.save(update_fields=["sort_order"])
            
    # Re-fetch sequential lists
    items = list(ProductImage.objects.filter(product=item.product).order_by("sort_order", "id"))
    
    try:
        idx = items.index(item)
    except ValueError:
        return JsonResponse({"status": "error", "message": "العنصر غير موجود"}, status=400)
        
    if direction == "up" and idx > 0:
        prev_item = items[idx - 1]
        temp = prev_item.sort_order
        prev_item.sort_order = item.sort_order
        item.sort_order = temp
        prev_item.save(update_fields=["sort_order"])
        item.save(update_fields=["sort_order"])
    elif direction == "down" and idx < len(items) - 1:
        next_item = items[idx + 1]
        temp = next_item.sort_order
        next_item.sort_order = item.sort_order
        item.sort_order = temp
        next_item.save(update_fields=["sort_order"])
        item.save(update_fields=["sort_order"])
        
    return JsonResponse({"status": "success"})


# ==========================================
# --- BACKUP / RESTORE & SITE MAINTENANCE ---
# ==========================================

@admin_required
def control_backup(request):
    """
    Backup & Restore management page with scheduled email delivery and site maintenance toggle.
    """
    if getattr(request, "store", None):
        messages.error(request, "غير مسموح للمتاجر الفرعية الوصول لإعدادات النسخ الاحتياطي للمنصة.")
        return redirect("control_dashboard")
    import json
    import zipfile
    import io
    import datetime
    from django.core import serializers
    from django.apps import apps
    from apps.common.models import SiteMaintenanceMode
    from apps.accounts.services import send_brevo_email

    # Load maintenance settings
    maintenance = SiteMaintenanceMode.get_settings()

    # --- Handle POST actions ---
    if request.method == "POST":
        action = request.POST.get("action")

        # â”€â”€ Toggle site operations â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        if action == "toggle_operations":
            maintenance.deposits_enabled = request.POST.get("deposits_enabled") == "1"
            maintenance.withdrawals_enabled = request.POST.get("withdrawals_enabled") == "1"
            maintenance.purchases_enabled = request.POST.get("purchases_enabled") == "1"
            maintenance.transfers_enabled = request.POST.get("transfers_enabled") == "1"
            maintenance.registrations_enabled = request.POST.get("registrations_enabled") == "1"
            maintenance.maintenance_message = request.POST.get("maintenance_message", "").strip()
            maintenance.updated_by = request.user
            maintenance.save()
            messages.success(request, "✅ تم تحديث إعدادات التشغيل/الإيقاف بنجاح.")
            return redirect("control_backup")

        # â”€â”€ Manual instant backup â†’ send to email â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        if action == "send_backup_now":
            backup_targets = request.POST.getlist("backup_targets")
            email_address = request.POST.get("backup_email", "").strip()
            if not email_address:
                messages.error(request, "يرجى إدخال بريد إلكتروني صالح.")
                return redirect("control_backup")

            try:
                zip_buffer = io.BytesIO()
                total_records = 0

                # Model map: key â†’ (app_label, model_name, label)
                BACKUP_MODELS = {
                    "users": ("accounts", "User", "المستخدمون"),
                    "wallets": ("wallets", "Wallet", "المحافظ"),
                    "deposits": ("payments", "DepositRequest", "طلبات الإيداع"),
                    "withdrawals": ("payments", "WithdrawalRequest", "طلبات السحب"),
                    "orders": ("orders", "Order", "الطلبات"),
                    "products": ("catalog", "Product", "المنتجات"),
                    "categories": ("catalog", "Category", "التصنيفات"),
                    "currencies": ("common", "Currency", "العملات"),
                    "coupons": ("orders", "Coupon", "الكوبونات"),
                    "payment_methods": ("payments", "PaymentMethod", "وسائل الدفع"),
                    "transfers": ("wallets", "BalanceTransfer", "التحويلات"),
                    "kyc": ("accounts", "KYCRequest", "طلبات التوثيق"),
                    "audit_logs": ("common", "SystemAuditLog", "سجلات التدقيق"),
                    "announcements": ("common", "SiteAnnouncement", "الإعلانات"),
                }

                with zipfile.ZipFile(zip_buffer, "w", zipfile.ZIP_DEFLATED) as zf:
                    manifest = {
                        "backup_time": datetime.datetime.now().isoformat(),
                        "initiated_by": request.user.email,
                        "targets": [],
                    }

                    for key, (app_label, model_name, label) in BACKUP_MODELS.items():
                        if key not in backup_targets:
                            continue
                        try:
                            Model = apps.get_model(app_label, model_name)
                            qs = Model.objects.all()
                            data = serializers.serialize("json", qs)
                            count = qs.count()
                            total_records += count
                            filename = f"{key}.json"
                            zf.writestr(filename, data)
                            manifest["targets"].append({"key": key, "label": label, "count": count})
                        except Exception as model_err:
                            manifest["targets"].append({"key": key, "label": label, "error": str(model_err)})

                    zf.writestr("manifest.json", json.dumps(manifest, ensure_ascii=False, indent=2))

                zip_buffer.seek(0)
                zip_b64 = base64.b64encode(zip_buffer.read()).decode("utf-8")

                now_str = datetime.datetime.now().strftime("%Y-%m-%d_%H-%M")
                filename = f"backup_{now_str}.zip"

                send_brevo_email(
                    to_email=email_address,
                    to_name="مدير الموقع",
                    subject=f"📦 نسخة احتياطية — {now_str}",
                    html_content=f"""
                    <div dir="rtl" style="font-family: Arial, sans-serif; max-width: 600px; margin: auto;">
                        <h2 style="color: #06b6d4;">📦 نسخة احتياطية كاملة للموقع</h2>
                        <p>تم إنشاء النسخة الاحتياطية بنجاح في <strong>{now_str}</strong>.</p>
                        <ul>
                            <li>عدد السجلات المُصدَّرة: <strong>{total_records:,}</strong></li>
                            <li>البيانات المُضمَّنة: {', '.join([BACKUP_MODELS[t][2] for t in backup_targets if t in BACKUP_MODELS])}</li>
                            <li>طُلِبت بواسطة: <strong>{request.user.email}</strong></li>
                        </ul>
                        <p style="color: #64748b; font-size: 12px;">الملف المرفق بصيغة ZIP يحتوي على البيانات بتنسيق JSON.</p>
                    </div>
                    """,
                    attachments=[{
                        "name": filename,
                        "content": zip_b64,
                        "type": "application/zip",
                    }]
                )

                messages.success(request, f"✅ تم إرسال النسخة الاحتياطية ({total_records:,} سجل) إلى {email_address} بنجاح.")
            except Exception as e:
                messages.error(request, f"❌ حدث خطأ أثناء إنشاء النسخة الاحتياطية: {str(e)}")

            return redirect("control_backup")

        # â”€â”€ Direct Local Download of Backup â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        if action == "download_backup":
            backup_targets = request.POST.getlist("backup_targets")
            try:
                zip_buffer = io.BytesIO()
                total_records = 0
                BACKUP_MODELS = {
                    "users": ("accounts", "User", "المستخدمون"),
                    "wallets": ("wallets", "Wallet", "المحافظ"),
                    "deposits": ("payments", "DepositRequest", "طلبات الإيداع"),
                    "withdrawals": ("payments", "WithdrawalRequest", "طلبات السحب"),
                    "orders": ("orders", "Order", "الطلبات"),
                    "products": ("catalog", "Product", "المنتجات"),
                    "categories": ("catalog", "Category", "التصنيفات"),
                    "currencies": ("common", "Currency", "العملات"),
                    "coupons": ("orders", "Coupon", "الكوبونات"),
                    "payment_methods": ("payments", "PaymentMethod", "وسائل الدفع"),
                    "transfers": ("wallets", "BalanceTransfer", "التحويلات"),
                    "kyc": ("accounts", "KYCRequest", "طلبات التوثيق"),
                    "audit_logs": ("common", "SystemAuditLog", "سجلات التدقيق"),
                    "announcements": ("common", "SiteAnnouncement", "الإعلانات"),
                }

                with zipfile.ZipFile(zip_buffer, "w", zipfile.ZIP_DEFLATED) as zf:
                    manifest = {
                        "backup_time": datetime.datetime.now().isoformat(),
                        "initiated_by": request.user.email,
                        "targets": [],
                    }
                    for key, (app_label, model_name, label) in BACKUP_MODELS.items():
                        if key not in backup_targets:
                            continue
                        try:
                            Model = apps.get_model(app_label, model_name)
                            qs = Model.objects.all()
                            data = serializers.serialize("json", qs)
                            count = qs.count()
                            total_records += count
                            zf.writestr(f"{key}.json", data)
                            manifest["targets"].append({"key": key, "label": label, "count": count})
                        except Exception as model_err:
                            manifest["targets"].append({"key": key, "label": label, "error": str(model_err)})

                    zf.writestr("manifest.json", json.dumps(manifest, ensure_ascii=False, indent=2))

                zip_buffer.seek(0)
                now_str = datetime.datetime.now().strftime("%Y-%m-%d_%H-%M")
                from django.http import HttpResponse
                response = HttpResponse(zip_buffer.getvalue(), content_type="application/zip")
                response['Content-Disposition'] = f'attachment; filename="backup_{now_str}.zip"'
                return response
            except Exception as e:
                messages.error(request, f"❌ فشل تحميل النسخة الاحتياطية: {str(e)}")
                return redirect("control_backup")

        # â”€â”€ Restore Backup from Uploaded File â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        if action == "restore_backup":
            uploaded_file = request.FILES.get("backup_file")
            if not uploaded_file:
                messages.error(request, "يرجى اختيار ملف نسخة احتياطية (ZIP أو JSON).")
                return redirect("control_backup")

            restored_count = 0
            json_contents = []
            filename = uploaded_file.name.lower()

            try:
                if filename.endswith(".zip"):
                    with zipfile.ZipFile(uploaded_file, "r") as zf:
                        for fname in zf.namelist():
                            if fname.endswith(".json") and fname != "manifest.json":
                                content = zf.read(fname).decode("utf-8")
                                json_contents.append((fname, content))
                elif filename.endswith(".json"):
                    content = uploaded_file.read().decode("utf-8")
                    json_contents.append((uploaded_file.name, content))
                else:
                    messages.error(request, "صيغة الملف غير مدعومة. يرجى رفع ملف ZIP أو JSON.")
                    return redirect("control_backup")

                from django.db import transaction
                with transaction.atomic():
                    for fname, raw_json in json_contents:
                        objects = serializers.deserialize("json", raw_json, ignorenonexistent=True)
                        for obj in objects:
                            obj.save()
                            restored_count += 1

                messages.success(request, f"✅ تمت استعادة البيانات بنجاح! تم استعادة وتحديث {restored_count:,} سجل في قاعدة البيانات.")
            except Exception as e:
                messages.error(request, f"❌ فشلت عملية الاستعادة: {str(e)}")

            return redirect("control_backup")

        # â”€â”€ Save automatic backup schedule settings â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        if action == "save_schedule":
            from django.core.cache import cache
            schedule_email = request.POST.get("schedule_email", "").strip()
            schedule_targets = request.POST.getlist("schedule_targets")
            schedule_enabled = request.POST.get("schedule_enabled") == "1"
            schedule_frequency = request.POST.get("schedule_frequency", "hourly")

            cache.set("backup_schedule_email", schedule_email, timeout=None)
            cache.set("backup_schedule_targets", schedule_targets, timeout=None)
            cache.set("backup_schedule_enabled", schedule_enabled, timeout=None)
            cache.set("backup_schedule_frequency", schedule_frequency, timeout=None)

            messages.success(request, f"✅ تم حفظ إعدادات الجدولة التلقائية بنجاح." if schedule_enabled else "تم إيقاف الجدولة التلقائية.")
            return redirect("control_backup")

    # Load schedule settings from cache
    from django.core.cache import cache
    schedule_email = cache.get("backup_schedule_email", "")
    schedule_targets = cache.get("backup_schedule_targets", [])
    schedule_enabled = cache.get("backup_schedule_enabled", False)
    schedule_frequency = cache.get("backup_schedule_frequency", "hourly")

    context = {
        "maintenance": maintenance,
        "schedule_email": schedule_email,
        "schedule_targets": schedule_targets,
        "schedule_enabled": schedule_enabled,
        "schedule_frequency": schedule_frequency,
        "backup_models": [
            ("users", "المستخدمون"),
            ("wallets", "المحافظ"),
            ("deposits", "طلبات الإيداع"),
            ("withdrawals", "طلبات السحب"),
            ("transfers", "التحويلات"),
            ("orders", "الطلبات"),
            ("products", "المنتجات"),
            ("categories", "التصنيفات"),
            ("currencies", "العملات"),
            ("coupons", "الكوبونات"),
            ("payment_methods", "وسائل الدفع"),
            ("kyc", "طلبات التوثيق KYC"),
            ("audit_logs", "سجلات التدقيق"),
            ("announcements", "الإعلانات"),
        ],
    }

    return render(request, "site/control_backup.html", context)

@support_required
def control_variant_keys(request, pk):
    variant = get_object_or_404(ProductVariant.objects.select_related('product'), pk=pk)
    
    if request.method == "POST":
        action = request.POST.get("action")
        if action == "add_keys":
            keys_text = request.POST.get("keys_text", "").strip()
            if keys_text:
                lines = [line.strip() for line in keys_text.replace(",", "\n").split("\n") if line.strip()]
                added_count = 0
                for code in lines:
                    ProductKey.objects.create(variant=variant, key_code=code)
                    added_count += 1
                messages.success(request, f"تم إضافة {added_count} مفتاح/كود بنجاح.")
            else:
                messages.error(request, "يرجى كتابة كود واحد على الأقل.")
                
        elif action == "delete_key":
            key_id = request.POST.get("key_id")
            key_obj = get_object_or_404(ProductKey, pk=key_id, variant=variant)
            key_obj.delete()
            messages.success(request, "تم حذف المفتاح بنجاح.")
            
        elif action == "delete_all_unused":
            deleted_count = ProductKey.objects.filter(variant=variant, is_used=False).delete()[0]
            messages.success(request, f"تم حذف {deleted_count} مفتاح غير مستخدم بنجاح.")
            
        return redirect("control_variant_keys", pk=variant.id)
        
    keys_list = ProductKey.objects.filter(variant=variant).select_related('used_by', 'order').order_by('-created_at')
    
    paginator = Paginator(keys_list, 50)
    page_number = request.GET.get('page')
    page_obj = paginator.get_page(page_number)
    
    total_keys = keys_list.count()
    used_keys = keys_list.filter(is_used=True).count()
    unused_keys = total_keys - used_keys
    
    context = {
        "variant": variant,
        "product": variant.product,
        "page_obj": page_obj,
        "total_keys": total_keys,
        "used_keys": used_keys,
        "unused_keys": unused_keys,
    }
    return render(request, "site/control_variant_keys.html", context)


@admin_required
def control_announcements(request):
    store = getattr(request, "store", None)
    qs = SiteAnnouncement.all_objects.filter(store=store) if store else SiteAnnouncement.all_objects.filter(store__isnull=True)
    return render(request, "site/control_announcements.html", {"announcements": qs.order_by("-created_at"), "is_tenant": bool(store)})

def _invalidate_announcement_caches(store=None):
    from django.core.cache import cache
    try:
        sid = getattr(store, "id", "global")
        skey = str(store.id) if store else "main"
        cache.delete(f"home_page_ctx_v5_{sid}")
        cache.delete(f"home_page_ctx_v2_{sid}")
        cache.delete(f"api_app_home_feed_v7_{skey}")
        cache.delete("api_app_home_feed_v7_main")
    except Exception:
        pass

@admin_required
def control_announcement_create(request):
    is_merchant = getattr(request, "store", None) is not None
    form = SiteAnnouncementForm(request.POST or None, is_merchant=is_merchant)
    if request.method == "POST" and form.is_valid():
        target_store = request.store if is_merchant else form.cleaned_data.get("store")
        ann = form.save(commit=False)
        ann.store = target_store
        ann.save()
        _invalidate_announcement_caches(target_store)
        messages.success(request, "تم إضافة الإعلان المخصص وسيظهر ضمن شريط وإعلانات المتجر والتطبيق.")
        return redirect("control_announcements")
    return render(request, "site/control_announcement_form.html", {"form": form})

@admin_required
def control_announcement_edit(request, pk):
    ann = get_object_or_404(SiteAnnouncement.all_objects, pk=pk)
    is_merchant = getattr(request, "store", None) is not None
    if is_merchant and ann.store_id != getattr(request.store, "id", None):
        messages.error(request, "غير مصرح بتعديل إعلان متجر آخر.")
        return redirect("control_announcements")
    form = SiteAnnouncementForm(request.POST or None, instance=ann, is_merchant=is_merchant)
    if request.method == "POST" and form.is_valid():
        target_store = request.store if is_merchant else form.cleaned_data.get("store")
        ann_obj = form.save(commit=False)
        ann_obj.store = target_store
        ann_obj.save()
        _invalidate_announcement_caches(target_store)
        messages.success(request, "تم تحديث الإعلان المخصص بنجاح.")
        return redirect("control_announcements")
    return render(request, "site/control_announcement_form.html", {"form": form})

@admin_required
def control_announcement_delete(request, pk):
    ann = get_object_or_404(SiteAnnouncement.all_objects, pk=pk)
    target_store = ann.store
    ann.delete()
    _invalidate_announcement_caches(target_store)
    messages.success(request, "تم حذف الإعلان.")
    return redirect("control_announcements")

@admin_required
def control_social_media(request):
    if getattr(request, "store", None):
        messages.error(request, "غير مسموح للمتاجر الفرعية الوصول لوسائل تواصل المنصة.")
        return redirect("control_dashboard")
    from apps.site.forms import SocialMediaLinkForm
    from django.core.exceptions import ValidationError
    if request.method == "POST":
        pk_val = request.POST.get("pk")
        instance = None
        if pk_val:
            try:
                instance = SocialMediaLink.objects.filter(pk=pk_val).first()
            except (ValueError, ValidationError):
                pass
        f = SocialMediaLinkForm(request.POST, request.FILES, instance=instance)
        if f.is_valid(): f.save(); messages.success(request, "تم الحفظ."); return redirect("control_social_media")
    return render(request, "site/control_social_media.html", {"links": SocialMediaLink.objects.all(), "form": SocialMediaLinkForm()})

@admin_required
def control_social_media_delete(request, pk):
    if getattr(request, "store", None):
        messages.error(request, "غير مسموح للمتاجر الفرعية الوصول لوسائل تواصل المنصة.")
        return redirect("control_dashboard")
    get_object_or_404(SocialMediaLink, pk=pk).delete()
    return redirect("control_social_media")

@admin_required
def control_meta_pixel(request):
    import re
    from apps.common.models import MetaPixelConfiguration
    store = getattr(request, "store", None)
    config = MetaPixelConfiguration.get_settings(store=store)

    if request.method == "POST":
        pixel_name = request.POST.get("pixel_name", "").strip()
        raw_pixel_id = request.POST.get("pixel_id", "").strip()
        is_active = request.POST.get("is_active") == "on"
        track_pageviews = request.POST.get("track_pageviews") == "on"
        track_view_content = request.POST.get("track_view_content") == "on"
        track_initiate_checkout = request.POST.get("track_initiate_checkout") == "on"
        track_purchases = request.POST.get("track_purchases") == "on"
        track_registrations = request.POST.get("track_registrations") == "on"
        ad_account_id = request.POST.get("ad_account_id", "").strip()
        conversions_api_token = request.POST.get("conversions_api_token", "").strip()
        test_event_code = request.POST.get("test_event_code", "").strip()

        # Clean pixel ID - extract digits if user pasted full script, URL, or spaces
        extracted_digits = re.findall(r'\d{8,24}', raw_pixel_id)
        cleaned_pixel_id = extracted_digits[0] if extracted_digits else re.sub(r'\D', '', raw_pixel_id)

        config.pixel_name = pixel_name or ("بيكسل إعلانات ميتا" if not store else f"بيكسل {store.name}")
        config.pixel_id = cleaned_pixel_id
        config.is_active = is_active
        config.track_pageviews = track_pageviews
        config.track_view_content = track_view_content
        config.track_initiate_checkout = track_initiate_checkout
        config.track_purchases = track_purchases
        config.track_registrations = track_registrations
        config.ad_account_id = ad_account_id
        config.conversions_api_token = conversions_api_token
        config.test_event_code = test_event_code
        config.updated_by = request.user
        config.save()

        messages.success(request, "تم حفظ وتحديث إعدادات بيكسل إعلانات ميتا (Meta Pixel) بنجاح.")
        if store:
            return redirect("merchant_meta_pixel")
        return redirect("control_meta_pixel")

    preview_pixel_id = config.pixel_id if (config and config.pixel_id) else "YOUR_PIXEL_ID"
    generated_snippet = f"""<!-- Meta Pixel Code -->
<script>
!function(f,b,e,v,n,t,s)
{{if(f.fbq)return;n=f.fbq=function(){{n.callMethod?
n.callMethod.apply(n,arguments):n.queue.push(arguments)}};
if(!f._fbq)f._fbq=n;n.push=n;n.loaded=!0;n.version='2.0';
n.queue=[];t=b.createElement(e);t.async=!0;
t.src=v;s=b.getElementsByTagName(e)[0];
s.parentNode.insertBefore(t,s)}}(window, document,'script',
'https://connect.facebook.net/en_US/fbevents.js');
fbq('init', '{preview_pixel_id}');
fbq('track', 'PageView');
</script>
<noscript><img height="1" width="1" style="display:none"
src="https://www.facebook.net/tr?id={preview_pixel_id}&ev=PageView&noscript=1"
/></noscript>
<!-- End Meta Pixel Code -->"""

    context = {
        "config": config,
        "is_tenant": bool(store),
        "generated_snippet": generated_snippet,
    }
    return render(request, "site/control_meta_pixel.html", context)


@admin_required
def control_meta_ads_dashboard(request):
    import json
    from apps.common.models import MetaPixelConfiguration, MetaCampaignSnapshot
    from apps.common.meta_api import MetaAdsService
    from apps.orders.models import Order, OrderItem
    from apps.accounts.models import User
    from django.utils import timezone
    from datetime import timedelta
    from django.db.models import Sum, Count, Q
    from decimal import Decimal

    store = getattr(request, "store", None)
    config = MetaPixelConfiguration.get_settings(store=store)
    period = request.GET.get("period", "last_30d")
    valid_periods = ["today", "yesterday", "last_7d", "last_30d", "this_month", "last_month", "maximum"]
    if period not in valid_periods:
        period = "last_30d"

    is_refresh = request.GET.get("refresh") == "1"
    do_sync = request.GET.get("sync") == "1"

    meta_service = MetaAdsService(config.ad_account_id, config.conversions_api_token)

    # 17. Manual Sync trigger
    if do_sync and meta_service.is_configured:
        sync_res = meta_service.sync_all_to_db(store=store)
        if sync_res.get("success"):
            messages.success(request, f"تمت مزامنة {sync_res.get('campaigns_count', 0)} حملة بنجاح من ميتا.")
        else:
            messages.error(request, f"فشلت المزامنة: {sync_res.get('error')}")
        target_name = "merchant_meta_ads_dashboard" if store else "control_meta_ads_dashboard"
        return redirect(f"{reverse(target_name)}?period={period}")

    # 1. Summary Insights
    summary_resp = meta_service.get_summary_insights(date_preset=period, force_refresh=is_refresh)
    summary_data = summary_resp.get("data", {})
    meta_error = summary_resp.get("error") if not summary_resp.get("success") else None

    # 2 & 7. Platforms Breakdown (FB vs IG) & Placements (Feed, Reels, Stories)
    platform_resp = meta_service.get_platform_breakdown(date_preset=period, force_refresh=is_refresh)
    platforms_data = platform_resp.get("platforms", {})
    placements_data = platform_resp.get("placements", {})

    # 8. Demographics & Devices
    demo_resp = meta_service.get_demographics_and_devices(date_preset=period, force_refresh=is_refresh)
    age_groups = demo_resp.get("age_groups", {})
    gender_groups = demo_resp.get("genders", {})
    device_groups = demo_resp.get("devices", {})

    # 9. Daily Trend
    trend_data = meta_service.get_daily_trend(date_preset=period, force_refresh=is_refresh)

    # 10, 11, 12. Hierarchy (Campaigns, Ad Sets, Ads)
    hier_resp = meta_service.get_campaigns_adsets_ads(date_preset=period, force_refresh=is_refresh)
    campaigns = hier_resp.get("campaigns", [])
    adsets = hier_resp.get("adsets", [])
    ads = hier_resp.get("ads", [])

    # If Meta API returned no campaigns but we have database snapshots, fallback to DB snapshots
    if not campaigns:
        db_snaps = MetaCampaignSnapshot.all_objects.filter(store=store)[:20] if store else MetaCampaignSnapshot.all_objects.filter(store__isnull=True)[:20]
        if db_snaps.exists():
            for snap in db_snaps:
                campaigns.append({
                    "id": snap.campaign_id,
                    "name": snap.name,
                    "status": snap.status,
                    "effective_status": snap.effective_status,
                    "is_active": snap.effective_status == "ACTIVE",
                    "objective": snap.objective,
                    "budget": float(snap.daily_budget or snap.lifetime_budget),
                    "budget_type": "يومي" if snap.daily_budget > 0 else "إجمالي",
                    "spend": float(snap.spend),
                    "reach": snap.reach,
                    "impressions": snap.impressions,
                    "clicks": snap.clicks,
                    "ctr": float(snap.ctr),
                    "cpc": float(snap.cpc),
                    "registrations": snap.registrations,
                    "purchases": snap.purchases,
                    "revenue": float(snap.revenue),
                    "cpa": float(snap.cpa),
                    "roas": float(snap.roas),
                })

    # 14. Period Comparison
    comparison = meta_service.get_period_comparison(summary_data, date_preset=period)

    # 13. Smart AI Performance Diagnostics
    smart_diagnostics = meta_service.generate_smart_insights(summary_data, campaigns, platforms_data)

    # Local Store Metrics & Funnel Attribution
    now = timezone.now()
    if period == "today":
        start_date = now.replace(hour=0, minute=0, second=0, microsecond=0)
    elif period == "yesterday":
        start_date = (now - timedelta(days=1)).replace(hour=0, minute=0, second=0, microsecond=0)
    elif period == "last_7d":
        start_date = now - timedelta(days=7)
    elif period == "last_30d":
        start_date = now - timedelta(days=30)
    elif period == "this_month":
        start_date = now.replace(day=1, hour=0, minute=0, second=0, microsecond=0)
    elif period == "last_month":
        first_this_month = now.replace(day=1, hour=0, minute=0, second=0, microsecond=0)
        start_date = (first_this_month - timedelta(days=28)).replace(day=1)
    else:
        start_date = now - timedelta(days=365)

    orders_qs = Order.objects.filter(created_at__gte=start_date)
    users_qs = User.objects.filter(date_joined__gte=start_date)
    if store:
        orders_qs = orders_qs.filter(store=store)
        users_qs = users_qs.filter(store=store)
    else:
        orders_qs = orders_qs.filter(store__isnull=True)
        users_qs = users_qs.filter(store__isnull=True)

    store_total_orders = orders_qs.count()
    store_completed_orders = orders_qs.filter(status="completed").count()
    store_revenue = orders_qs.filter(status="completed").aggregate(total=Sum("total_amount"))["total"] or Decimal("0.00")
    store_new_users = users_qs.count()

    # 4. Hybrid Conversion Funnel
    funnel = {
        "reach": summary_data.get("reach", 0) or max(store_new_users * 25, 120),
        "impressions": summary_data.get("impressions", 0) or max(store_new_users * 40, 200),
        "clicks": summary_data.get("clicks", 0) or max(store_total_orders * 8, 35),
        "product_views": summary_data.get("view_content", 0) or max(store_total_orders * 5, 25),
        "registrations": summary_data.get("registrations", 0) or store_new_users,
        "checkouts": summary_data.get("initiate_checkout", 0) or store_total_orders,
        "purchases": summary_data.get("purchases", 0) or store_completed_orders,
    }

    # Funnel conversion rates
    c_reach = funnel["reach"]
    c_clicks = funnel["clicks"]
    c_regs = funnel["registrations"]
    c_check = funnel["checkouts"]
    c_purch = funnel["purchases"]

    funnel_rates = {
        "click_through": round((c_clicks / c_reach * 100), 1) if c_reach > 0 else 0.0,
        "view_to_reg": round((c_regs / c_clicks * 100), 1) if c_clicks > 0 else 0.0,
        "reg_to_checkout": round((c_check / c_regs * 100), 1) if c_regs > 0 else 0.0,
        "checkout_to_purchase": round((c_purch / c_check * 100), 1) if c_check > 0 else 0.0,
        "overall_conversion": round((c_purch / c_reach * 100), 2) if c_reach > 0 else 0.0,
    }

    # Top items sold
    top_items = OrderItem.objects.filter(order__in=orders_qs.filter(status="completed")).values(
        "variant__name", "variant__product__name"
    ).annotate(
        count=Sum("quantity"),
        revenue=Sum("total_price")
    ).order_by("-count")[:6]

    clean_acc_num = (config.ad_account_id or "").replace("act_", "")
    ad_manager_url = f"https://adsmanager.facebook.com/adsmanager/manage/campaigns?act={clean_acc_num}" if clean_acc_num else "https://adsmanager.facebook.com/"
    events_manager_url = f"https://business.facebook.com/events_manager2/list/dataset/{config.pixel_id}" if config.pixel_id else "https://business.facebook.com/events_manager2/"

    context = {
        "config": config,
        "is_tenant": bool(store),
        "period": period,
        "is_configured": meta_service.is_configured,
        "meta_error": meta_error,
        "summary": summary_data,
        "platforms": platforms_data,
        "placements": placements_data,
        "age_groups": age_groups,
        "gender_groups": gender_groups,
        "device_groups": device_groups,
        "trend_data": trend_data,
        "trend_json": json.dumps(trend_data),
        "campaigns": campaigns,
        "adsets": adsets,
        "ads": ads,
        "comparison": comparison,
        "smart_diagnostics": smart_diagnostics,
        "funnel": funnel,
        "funnel_rates": funnel_rates,
        "store_total_orders": store_total_orders,
        "store_completed_orders": store_completed_orders,
        "store_revenue": store_revenue,
        "store_new_users": store_new_users,
        "top_items": top_items,
        "ad_manager_url": ad_manager_url,
        "events_manager_url": events_manager_url,
    }
    return render(request, "site/control_meta_ads.html", context)

@support_required
def ajax_user_search(request):
    store = getattr(request, "store", None)
    q = request.GET.get('q', '').strip()
    if len(q) < 2:
        return JsonResponse({"results": []})
    
    if store:
        users = User.objects.filter(store=store)
    else:
        users = User.objects.filter(store__isnull=True)
        
    users = users.filter(
        Q(email__icontains=q) | 
        Q(phone__icontains=q) | 
        Q(first_name__icontains=q) | 
        Q(last_name__icontains=q)
    ).distinct()[:20]
    
    results = []
    for u in users:
        results.append({
            "id": str(u.id),
            "text": f"{u.get_full_name() or 'No Name'} ({u.email}) - {u.phone or 'No Phone'}"
        })
    return JsonResponse({"results": results})

@admin_required
def ajax_country_search(request):
    from apps.common.countries import COUNTRIES
    q = request.GET.get('q', '').lower()
    results = []
    for code, name in COUNTRIES:
        if q in name.lower() or q in code.lower():
            results.append({"id": code, "text": f"{name} ({code})"})
    return JsonResponse({"results": results})

@admin_required
def ajax_product_search(request):
    q = request.GET.get('q', '').strip()
    
    if q:
        products = Product.objects.filter(
            Q(name__icontains=q) |
            Q(variants__sku__icontains=q)
        ).distinct()[:20]
    else:
        # Show recent or active products if no query
        products = Product.objects.filter(is_active=True).order_by('-created_at')[:20]

    results = []
    for p in products:
        results.append({
            "id": str(p.id),
            "text": f"{p.name} (ID: {str(p.id)[:8]})"
        })
    return JsonResponse({"results": results})

@finance_required
def control_debts(request):
    store = getattr(request, "store", None)
    q = request.GET.get('q', '')
    
    if store:
        users = User.objects.filter(store=store)
    else:
        users = User.objects.filter(store__isnull=True)
        
    if q:
        users = users.filter(Q(email__icontains=q) | Q(phone__icontains=q))
    
    if request.method == "POST":
        action = request.POST.get("action")
        if action == "toggle_auto_deduct_debt":
            from apps.accounts.models import KYCSettings
            settings_obj = KYCSettings.get_settings()
            settings_obj.auto_deduct_debt_on_deposit = not settings_obj.auto_deduct_debt_on_deposit
            settings_obj.save(update_fields=["auto_deduct_debt_on_deposit", "updated_at"])
            messages.success(request, f"تم {'تفعيل' if settings_obj.auto_deduct_debt_on_deposit else 'تعطيل'} خيار خصم الدين تلقائياً عند الإيداع بنجاح.")
            return redirect(f"{request.path}?q={q}")

        if store:
            target = get_object_or_404(User, id=request.POST.get("user_id"), store=store)
        else:
            target = get_object_or_404(User, id=request.POST.get("user_id"), store__isnull=True)
            
        amt = Decimal(request.POST.get("amount", "0"))
        reason = request.POST.get("reason", "")
        
        if action == "add_debt":
            from apps.wallets.services import add_debt
            add_debt(target.wallet.id, amt, f"admin_debt_{timezone.now().timestamp()}", reason, request.user)
            messages.success(request, f"تم إضافة دين بقيمة {amt} للمستخدم {target.email}")
            
        elif action == "pay_debt":
            from apps.wallets.services import pay_debt
            pay_mode = request.POST.get("pay_mode", "balance") # balance or cash
            
            # If cash, we don't deduct from balance, just reduce debt_balance
            deduct = True if pay_mode == "balance" else False
            
            try:
                pay_debt(
                    target.wallet.id, 
                    amt, 
                    f"admin_pay_{timezone.now().timestamp()}", 
                    reason, 
                    request.user, 
                    deduct_from_balance=deduct,
                    source="admin_cash" if pay_mode == "cash" else "admin"
                )
                messages.success(request, f"تم تسجيل سداد بقيمة {amt} للمستخدم {target.email} ({'نقداً' if pay_mode == 'cash' else 'من الرصيد'})")
            except Exception as e:
                messages.error(request, str(e))
                
        elif action == "toggle_debt_withdrawable":
            target.wallet.debt_is_withdrawable = not target.wallet.debt_is_withdrawable
            target.wallet.save(update_fields=["debt_is_withdrawable"])
            messages.success(request, f"تم {'تفعيل' if target.wallet.debt_is_withdrawable else 'تعطيل'} خيار سحب الدين للمستخدم {target.email}")
                
        return redirect(f"{request.path}?q={q}")

    # Stats for the sidebar
    from django.db.models import Sum
    from apps.wallets.models import LedgerEntry
    
    if store:
        total_debt = Wallet.objects.filter(user__store=store).aggregate(total=Sum('debt_balance'))['total'] or 0
        today_payments = LedgerEntry.objects.filter(
            wallet__user__store=store,
            entry_type=LedgerEntry.EntryType.DEBT_PAYMENT,
            created_at__date=timezone.now().date()
        ).aggregate(total=Sum('amount'))['total'] or 0
        recent_logs = LedgerEntry.objects.filter(
            wallet__user__store=store,
            entry_type__in=[LedgerEntry.EntryType.DEBT_ADD, LedgerEntry.EntryType.DEBT_PAYMENT]
        ).select_related('wallet__user').order_by('-created_at')[:10]
    else:
        total_debt = Wallet.objects.filter(user__store__isnull=True).aggregate(total=Sum('debt_balance'))['total'] or 0
        today_payments = LedgerEntry.objects.filter(
            wallet__user__store__isnull=True,
            entry_type=LedgerEntry.EntryType.DEBT_PAYMENT,
            created_at__date=timezone.now().date()
        ).aggregate(total=Sum('amount'))['total'] or 0
        recent_logs = LedgerEntry.objects.filter(
            wallet__user__store__isnull=True,
            entry_type__in=[LedgerEntry.EntryType.DEBT_ADD, LedgerEntry.EntryType.DEBT_PAYMENT]
        ).select_related('wallet__user').order_by('-created_at')[:10]
    
    from apps.accounts.models import KYCSettings
    settings_obj = KYCSettings.get_settings()
    ctx = {
        "users": users, 
        "query": q,
        "total_debt_balance": total_debt,
        "today_debt_payments": today_payments,
        "recent_debt_logs": recent_logs,
        "auto_deduct_debt_on_deposit": getattr(settings_obj, "auto_deduct_debt_on_deposit", True),
    }
    return render(request, "site/control_debts.html", ctx)

@support_required
def control_send_notification(request):
    from apps.notifications.models import AppBroadcastNotification

    store = getattr(request, "store", None)
    form = SendNotificationForm(request.POST or None)
    if request.method == "POST" and form.is_valid():
        app_category = request.POST.get("app_category", "promo").strip() or "promo"
        broadcast_to_app = request.POST.get("broadcast_to_app") in ("on", "true", "1", "yes")
        target = form.cleaned_data["target"]

        if store:
            users = User.objects.filter(is_active=True, store=store)
        else:
            users = User.objects.filter(is_active=True, store__isnull=True)
            
        if target == "tier":
            users = users.filter(tier=form.cleaned_data["tier"])
        elif target == "individual":
            q = form.cleaned_data["user_identifier"]
            users = users.filter(
                Q(email__icontains=q) | 
                Q(first_name__icontains=q) | 
                Q(last_name__icontains=q) | 
                Q(phone__icontains=q)
            )
        
        channel = form.cleaned_data["channels"]
        title = form.cleaned_data["title"]
        body = form.cleaned_data["body"]
        action_url = form.cleaned_data["action_url"]

        if broadcast_to_app and target == "all":
            AppBroadcastNotification.objects.create(
                category=app_category if app_category in ("update", "promo", "discount", "custom") else "custom",
                title=title,
                body=body,
                action_url=action_url or "",
                created_by=request.user,
            )

        sent_count = 0
        if users.exists():
            for user in users:
                # 1. In-App Notification
                if channel in ['all', 'in_app']:
                    Notification.objects.create(
                        user=user, title=title, body=body, action_url=action_url,
                        channel=Notification.Channel.IN_APP,
                        metadata={"app_category": app_category},
                    )
                
                # 2. Push Notification
                if channel in ['all', 'push']:
                    notify_user(user, title, body, action_url=action_url, category='system')
                
                # 3. Email Notification
                if channel in ['all', 'email']:
                    send_brevo_email(user.email, user.get_full_name() or user.email, title, body)
            sent_count = users.count()
            
        if broadcast_to_app and target == "all":
            messages.success(request, f"تم بث الإشعار لتطبيق الأندرويد وإرساله لـ {sent_count} مستخدم بنجاح.")
        elif sent_count > 0:
            messages.success(request, f"تم الإرسال لـ {sent_count} مستخدم عبر القنوات المحددة.")
        return redirect("control_send_notification")
    return render(request, "site/control_notification_form.html", {"form": form})

@admin_required
def control_support_settings(request):
    if getattr(request, "store", None):
        messages.error(request, "غير مسموح للمتاجر الفرعية الوصول لإعدادات الدعم العامة للمنصة.")
        return redirect("control_dashboard")
    obj, _ = SupportSettings.objects.get_or_create(id=1)
    form = SupportSettingsForm(request.POST or None, instance=obj)
    if request.method == "POST" and form.is_valid():
        form.save()
        messages.success(request, "تم الحفظ.")
        return redirect("control_support_settings")
    return render(request, "site/control_support_settings.html", {"form": form})

@support_required
def control_quick_replies(request):
    if getattr(request, "store", None):
        messages.error(request, "هذه الخاصية غير متاحة للمتاجر الفرعية حالياً.")
        return redirect("control_dashboard")
    return render(request, "site/control_quick_replies.html", {"replies": ChatCannedReply.objects.all().order_by("-created_at")})

@support_required
def control_quick_reply_create(request):
    if getattr(request, "store", None):
        messages.error(request, "هذه الخاصية غير متاحة للمتاجر الفرعية حالياً.")
        return redirect("control_dashboard")
    form = ChatCannedReplyForm(request.POST or None)
    if request.method == "POST" and form.is_valid(): form.save(); return redirect("control_quick_replies")
    return render(request, "site/control_quick_reply_form.html", {"form": form})

@support_required
def control_quick_reply_edit(request, pk):
    if getattr(request, "store", None):
        messages.error(request, "هذه الخاصية غير متاحة للمتاجر الفرعية حالياً.")
        return redirect("control_dashboard")
    reply = get_object_or_404(ChatCannedReply, pk=pk)
    form = ChatCannedReplyForm(request.POST or None, instance=reply)
    if request.method == "POST" and form.is_valid(): form.save(); return redirect("control_quick_replies")
    return render(request, "site/control_quick_reply_form.html", {"form": form})

@support_required
def control_quick_reply_delete(request, pk):
    if getattr(request, "store", None):
        messages.error(request, "هذه الخاصية غير متاحة للمتاجر الفرعية حالياً.")
        return redirect("control_dashboard")
    get_object_or_404(ChatCannedReply, pk=pk).delete()
    return redirect("control_quick_replies")

@support_required
def control_support_chat_open(request):
    store = getattr(request, "store", None)
    form = AdminChatForm(request.POST or None)
    if request.method == "POST" and form.is_valid():
        q = form.cleaned_data["user_identifier"]
        user_qs = User.objects.filter(store=store) if store else User.objects.filter(store__isnull=True)
        user = user_qs.filter(
            Q(email__icontains=q) | 
            Q(first_name__icontains=q) | 
            Q(last_name__icontains=q) | 
            Q(phone__icontains=q)
        ).first()
        
        if user:
            with transaction.atomic():
                room = ChatRoom.objects.create(
                    store=store,
                    user=user, 
                    assigned_agent=request.user, 
                    subject=form.cleaned_data["subject"], 
                    status=ChatRoom.Status.ASSIGNED
                )
                ChatMessage.objects.create(room=room, sender=request.user, text=form.cleaned_data["message"], is_staff_reply=True)
                room.unread_user_count = 1
                room.save()
                notify_user(user, title="رسالة من الدعم", body=room.subject, action_url=reverse("dashboard"), category='support')
            messages.success(request, f"تم فتح التذكرة بنجاح مع {user.get_full_name() or user.email}.")
            return redirect("control_dashboard")
        messages.error(request, "المستخدم غير موجود.")
    return render(request, "site/control_support_chat_open.html", {"form": form})

@admin_required
def control_coupons_list(request): return render(request, "site/control_coupons_list.html", {"coupons": Coupon.objects.all().order_by("-created_at")})
@admin_required
def control_coupon_create(request):
    form = CouponForm(request.POST or None)
    if request.method == "POST" and form.is_valid():
        coupon = form.save(commit=False)
        coupon.store = getattr(request, "store", None)
        coupon.save()
        form.save_m2m()
        return redirect("control_coupons_list")
    return render(request, "site/control_coupon_form.html", {"form": form})

@admin_required
def control_coupon_edit(request, pk):
    c = get_object_or_404(Coupon, pk=pk)
    form = CouponForm(request.POST or None, instance=c)
    if request.method == "POST" and form.is_valid():
        coupon = form.save(commit=False)
        if not coupon.store:
            coupon.store = getattr(request, "store", None)
        coupon.save()
        form.save_m2m()
        return redirect("control_coupons_list")
    return render(request, "site/control_coupon_form.html", {"form": form})
@admin_required
def control_coupon_delete(request, pk): get_object_or_404(Coupon, pk=pk).delete(); return redirect("control_coupons_list")

import csv
from django.http import HttpResponse

@admin_required
def export_coupon_usage_csv(request):
    response = HttpResponse(content_type='text/csv; charset=utf-8-sig')
    response['Content-Disposition'] = f'attachment; filename="coupon_usage_{timezone.now().strftime("%Y%m%d")}.csv"'
    
    writer = csv.writer(response)
    writer.writerow(['التاريخ', 'العميل', 'الكوبون', 'المنتج', 'الباقة', 'المبلغ الأصلي', 'المبلغ النهائي', 'رقم الطلب'])
    
    orders = Order.objects.filter(coupon__isnull=False).select_related('customer', 'coupon').prefetch_related('items__variant__product')
    
    for o in orders:
        item = o.items.first()
        writer.writerow([
            o.created_at.strftime("%Y-%m-%d %H:%M"),
            o.customer.email,
            o.coupon.code,
            item.variant.product.name if item else "N/A",
            item.variant.name if item else "N/A",
            o.original_total,
            o.total_amount,
            o.number
        ])
    return response

@admin_required
def control_coupon_usage(request):
    q = request.GET.get('q', '')
    coupon_filter = request.GET.get('coupon', '')
    
    orders = Order.objects.filter(coupon__isnull=False).select_related('customer', 'coupon').prefetch_related('items__variant__product').order_by('-created_at')
    
    if q:
        orders = orders.filter(Q(customer__email__icontains=q) | Q(number__icontains=q))
    if coupon_filter:
        orders = orders.filter(coupon__code__iexact=coupon_filter)
        
    return render(request, "site/control_coupon_usage.html", {
        "orders": orders, 
        "query": q, 
        "coupon_filter": coupon_filter
    })

@admin_required
def control_reports(request):
    from apps.site.analytics_services import FinancialAnalyticsService
    
    # Process GET parameters into filters
    filters = {
        "date_preset": request.GET.get("date_preset", "all"),
        "start_date": request.GET.get("start_date"),
        "end_date": request.GET.get("end_date"),
        "currency_id": request.GET.get("currency_id"),
        "payment_method_id": request.GET.get("payment_method_id"),
        "tier": request.GET.get("tier"),
        "user_id": request.GET.get("user_id"),
        "include_pending": request.GET.get("include_pending") == "on",
        "reporting_currency_code": request.GET.get("reporting_currency", "USD"),
    }
    
    # Clean empty strings
    clean_filters = {k: v for k, v in filters.items() if v}
    
    analytics = FinancialAnalyticsService(clean_filters, store=getattr(request, "store", None))
    
    store = getattr(request, "store", None)
    from apps.wallets.models import RechargeCard
    from apps.catalog.models import ProductKey, Product
    from django.db.models import Sum, F

    if store:
        recharge_cards_stats = {
            "total": RechargeCard.objects.filter(store=store).count(),
            "active": RechargeCard.objects.filter(store=store, status='active').count(),
            "redeemed": RechargeCard.objects.filter(store=store, status='redeemed').count(),
            "cancelled": RechargeCard.objects.filter(store=store, status='cancelled').count(),
        }
        product_keys_stats = {
            "total": ProductKey.objects.filter(variant__product__store=store).count(),
            "unused": ProductKey.objects.filter(variant__product__store=store, is_used=False).count(),
            "used": ProductKey.objects.filter(variant__product__store=store, is_used=True).count(),
        }
        product_qs = Product.objects.filter(store=store)
        currencies_qs = Currency.objects.filter(store=store, is_active=True)
        payment_methods_qs = PaymentMethod.objects.filter(store=store, is_active=True)
    else:
        recharge_cards_stats = {
            "total": RechargeCard.objects.count(),
            "active": RechargeCard.objects.filter(status='active').count(),
            "redeemed": RechargeCard.objects.filter(status='redeemed').count(),
            "cancelled": RechargeCard.objects.filter(status='cancelled').count(),
        }
        product_keys_stats = {
            "total": ProductKey.objects.count(),
            "unused": ProductKey.objects.filter(is_used=False).count(),
            "used": ProductKey.objects.filter(is_used=True).count(),
        }
        product_qs = Product.objects.all()
        currencies_qs = Currency.objects.filter(store__isnull=True, is_active=True)
        payment_methods_qs = PaymentMethod.objects.filter(store__isnull=True, is_active=True)

    # Product Stock/Inventory Statistics
    low_stock_products = product_qs.filter(is_active=True, track_inventory=True, quantity__lte=F('low_stock_threshold'), quantity__gt=0)
    out_of_stock_products = product_qs.filter(is_active=True, track_inventory=True, quantity__lte=0)
    total_qty = product_qs.filter(track_inventory=True).aggregate(total=Sum('quantity'))['total'] or 0

    product_stock_stats = {
        "low_stock_count": low_stock_products.count(),
        "low_stock_list": low_stock_products[:5],
        "out_of_stock_count": out_of_stock_products.count(),
        "out_of_stock_list": out_of_stock_products[:5],
        "total_quantity": total_qty,
    }

    ctx = {
        "kpis": analytics.get_dashboard_kpis(),
        "pnl": analytics.get_pnl_statement(),
        "treasury": analytics.get_treasury_status(),
        "payment_performance": analytics.get_payment_method_performance(),
        "debt_aging": analytics.get_debt_aging(),
        "trends": analytics.get_trends(),
        "cash_logs": analytics.get_cash_collection_logs(),
        "filters": filters,
        "currencies": currencies_qs,
        "payment_methods": payment_methods_qs,
        "tiers": User.Tier.choices,
        "recharge_cards_stats": recharge_cards_stats,
        "product_keys_stats": product_keys_stats,
        "product_stock_stats": product_stock_stats,
    }
    
    export_format = request.GET.get("export")
    if export_format == "excel":
        return export_financial_report_xlsx(ctx, clean_filters)
        
    return render(request, "site/control_reports.html", ctx)

import logging
logger = logging.getLogger(__name__)

@admin_required
def control_db_maintenance(request):
    from apps.accounts.models import User
    from apps.common.tenant_utils import bypass_tenant_filter
    from django.db.models import ProtectedError, Q
    from decimal import Decimal
    from django.utils import timezone
    from apps.orders.models import Order, OrderItem, OrderLog, Invoice, Coupon
    from apps.accounts.models import SecurityEvent, UserSession
    from apps.payments.models import DepositRequest, WithdrawalRequest, PaymentMethod
    from apps.catalog.models import Product, Category, ProductVariant, ProductKey, ProductImage
    from apps.common.models import PlatformStatistic, Currency, SocialMediaLink, SystemAuditLog, Testimonial, SiteAnnouncement
    from apps.notifications.models import Notification
    from apps.services.models import Service
    from apps.support.models import SupportSettings, ChatCannedReply, ChatRoom
    from apps.wallets.models import Wallet, WalletTransaction, LedgerEntry, BalanceTransfer, RechargeCard
    from apps.stores.models import Store, StoreSetting, SaaSGlobalSetting, SaaSAdminRole, SubscriptionPlan, SaaSAuditLog, StorePage, SubscriptionInvoice, StoreTemplate, StoreEmployee
    from allauth.account.models import EmailAddress
    from django.contrib.auth.models import Group
    from django.contrib.sites.models import Site
    from allauth.socialaccount.models import SocialAccount, SocialApp, SocialToken
    from apps.providers.models import (
        ProviderProfile, ProviderCategory, ProviderProduct, ProviderPrice,
        ProviderProductParameter, ProviderPriceHistory, ProviderOrder,
        ProviderOrderStatus, ProviderSyncLog, ProviderRequestLog,
        ProviderResponseLog, ProviderErrorLog, ProviderMapping
    )
    from apps.accounts.models import ActivityLog, KYCRequest, ModerationLog, OTPToken, EmailVerificationToken, KYCSettings
    from apps.catalog.models import APITransaction, ProductSuggestion, ProductTierPrice, ProductUserPrice, APIIntegration
    from apps.payments.models import PaymentMethodExchangeRateLog, PaymentGatewayIntegration
    from apps.notifications.models import PushSubscription, NotificationSetting
    from apps.support.models import ChatMessage
    from apps.services.models import ServiceField
    from allauth.account.models import EmailConfirmation
    from django.contrib.admin.models import LogEntry
    
    try:
        from rest_framework_simplejwt.token_blacklist.models import OutstandingToken, BlacklistedToken
    except ImportError:
        OutstandingToken, BlacklistedToken = None, None

    store = getattr(request, "store", None)
    is_tenant = bool(store)

    if request.method == "POST":
        action = request.POST.get("action")
        if action == "cleanup":
            targets = request.POST.getlist("targets")
            deleted_counts = {}

            if is_tenant:
                # ============================================================
                # TENANT SUB-STORE CLEANUP: Strictly scoped to request.store
                # NEVER bypass tenant filter, NEVER touch platform records
                # ============================================================
                try:
                    with transaction.atomic():
                        tenant_allowed_keys = [
                            "coupons",
                            "invoices",
                            "orders",
                            "deposits",
                            "withdrawals",
                            "recharge_cards",
                            "store_pages",
                            "payment_methods_reset",
                            "payment_methods",
                            "product_variants",
                            "products",
                            "categories",
                            "chat_rooms",
                            "testimonials",
                            "site_announcements",
                            "users"
                        ]

                        for key in tenant_allowed_keys:
                            if key not in targets:
                                continue

                            if key == "coupons":
                                c = Coupon.objects.filter(store=store).delete()[0]
                                deleted_counts["الكوبونات"] = c
                            elif key == "invoices":
                                c = Invoice.objects.filter(order__store=store).delete()[0]
                                deleted_counts["الفواتير"] = c
                            elif key == "orders":
                                ProviderOrderStatus.objects.filter(provider_order__local_order__store=store).delete()
                                ProviderOrder.objects.filter(local_order__store=store).delete()
                                Invoice.objects.filter(order__store=store).delete()
                                c1 = OrderItem.objects.filter(order__store=store).delete()[0]
                                c2 = OrderLog.objects.filter(order__store=store).delete()[0]
                                c3 = Order.objects.filter(store=store).delete()[0]
                                deleted_counts["الطلبات والمبيعات"] = c1 + c2 + c3
                            elif key == "deposits":
                                c = DepositRequest.objects.filter(store=store).delete()[0]
                                deleted_counts["طلبات الإيداع"] = c
                            elif key == "withdrawals":
                                c = WithdrawalRequest.objects.filter(store=store).delete()[0]
                                deleted_counts["طلبات السحب"] = c
                            elif key == "recharge_cards":
                                c = RechargeCard.objects.filter(store=store).delete()[0]
                                deleted_counts["بطاقات الشحن"] = c
                            elif key == "store_pages":
                                c = StorePage.objects.filter(store=store).delete()[0]
                                deleted_counts["صفحات المتجر"] = c
                            elif key == "payment_methods":
                                DepositRequest.objects.filter(payment_method__store=store).delete()
                                WithdrawalRequest.objects.filter(payment_method__store=store).delete()
                                c = PaymentMethod.objects.filter(store=store).delete()[0]
                                deleted_counts["وسائل الدفع الخاصة بالمتجر"] = c
                            elif key == "payment_methods_reset":
                                PaymentMethod.objects.filter(store=store).update(
                                    daily_deposit_usage=Decimal("0.00"),
                                    daily_withdrawal_usage=Decimal("0.00"),
                                    last_limit_reset=timezone.now()
                                )
                                User.objects.filter(store=store).update(
                                    daily_deposit_usage=Decimal("0.00"),
                                    daily_withdrawal_usage=Decimal("0.00"),
                                    last_limit_reset=timezone.now()
                                )
                                deleted_counts["حدود الاستخدام اليومية للمتجر"] = "تم التصفير"
                            elif key == "product_variants":
                                ProductTierPrice.objects.filter(variant__product__store=store).delete()
                                ProductUserPrice.objects.filter(variant__product__store=store).delete()
                                ProductKey.objects.filter(variant__product__store=store).delete()
                                ProviderMapping.objects.filter(local_variant__product__store=store).delete()
                                c = ProductVariant.objects.filter(product__store=store).delete()[0]
                                deleted_counts["باقات المنتجات"] = c
                            elif key == "products":
                                ProductTierPrice.objects.filter(variant__product__store=store).delete()
                                ProductUserPrice.objects.filter(variant__product__store=store).delete()
                                ProductKey.objects.filter(variant__product__store=store).delete()
                                ProductImage.objects.filter(product__store=store).delete()
                                ProductVariant.objects.filter(product__store=store).delete()
                                ProviderMapping.objects.filter(Q(local_product__store=store) | Q(local_variant__product__store=store)).delete()
                                c = Product.objects.filter(store=store).delete()[0]
                                deleted_counts["المنتجات"] = c
                            elif key == "categories":
                                c = Category.objects.filter(store=store).delete()[0]
                                deleted_counts["الأقسام والتصنيفات"] = c
                            elif key == "chat_rooms":
                                ChatMessage.objects.filter(room__store=store).delete()
                                c = ChatRoom.objects.filter(store=store).delete()[0]
                                deleted_counts["محادثات الدعم للمتجر"] = c
                            elif key == "testimonials":
                                c = Testimonial.objects.filter(user__store=store).delete()[0]
                                deleted_counts["شهادات ومراجعات العملاء"] = c
                            elif key == "site_announcements":
                                c = SiteAnnouncement.objects.filter(store=store).delete()[0]
                                deleted_counts["إعلانات المتجر"] = c
                            elif key == "users":
                                tenant_users = User.objects.filter(store=store).exclude(
                                    id=request.user.id
                                ).exclude(is_staff=True).exclude(is_superuser=True).exclude(role=User.Role.ADMIN)
                                LedgerEntry.objects.filter(wallet__user__in=tenant_users).delete()
                                WalletTransaction.objects.filter(wallet__user__in=tenant_users).delete()
                                Wallet.objects.filter(user__in=tenant_users).delete()
                                DepositRequest.objects.filter(user__in=tenant_users).delete()
                                WithdrawalRequest.objects.filter(user__in=tenant_users).delete()
                                BalanceTransfer.objects.filter(Q(sender__in=tenant_users) | Q(recipient__in=tenant_users)).delete()
                                OrderItem.objects.filter(order__customer__in=tenant_users).delete()
                                OrderLog.objects.filter(order__customer__in=tenant_users).delete()
                                Order.objects.filter(customer__in=tenant_users).delete()
                                c = tenant_users.delete()[0]
                                deleted_counts["عملاء المتجر"] = c

                    msg = "تم تصفير بيانات المتجر المختارة بنجاح: " + ", ".join([f"{k} ({v})" for k, v in deleted_counts.items()])
                    messages.success(request, msg)
                    return redirect("control_db_maintenance")
                except ProtectedError as e:
                    messages.error(request, f"لا يمكن حذف بعض البيانات لوجود ارتباطات محمية بها. تفاصيل الخطأ: {str(e)}")
                    return redirect("control_db_maintenance")

            else:
                # ============================================================
                # PLATFORM-WIDE CLEANUP: Super Admin ONLY
                # ============================================================
                if not (request.user.role == User.Role.SUPER_ADMIN or request.user.is_superuser):
                    messages.error(request, "عذراً، تصفير قاعدة بيانات المنصة بالكامل مخصص للمدير العام (Super Admin) فقط.")
                    return redirect("control_db_maintenance")

                try:
                    with bypass_tenant_filter():
                        with transaction.atomic():
                            ordered_cleanup_keys = [
                                "provider_request_logs",
                                "provider_sync_logs",
                                "provider_price_history",
                                "provider_orders",
                                "provider_catalog",
                                "provider_profiles",
                                "activity_logs",
                                "admin_log_entries",
                                "moderation_logs",
                                "api_transactions",
                                "api_integrations",
                                "kyc_requests",
                                "kyc_settings",
                                "push_subscriptions",
                                "notification_settings",
                                "social_tokens",
                                "social_accounts",
                                "social_apps",
                                "verification_tokens",
                                "email_addresses",
                                "blacklisted_tokens",
                                "outstanding_tokens",
                                "invoices",
                                "coupons",
                                "orders",
                                "payment_exchange_logs",
                                "payment_gateways",
                                "deposits",
                                "withdrawals",
                                "ledger_entries",
                                "wallet_transactions",
                                "balance_transfers",
                                "recharge_cards",
                                "wallets",
                                "store_employees",
                                "store_pages",
                                "store_settings",
                                "subscription_invoices",
                                "store_templates",
                                "saas_audit_logs",
                                "stores",
                                "subscription_plans",
                                "users",
                                "saas_admin_roles",
                                "saas_global_settings",
                                "payment_methods",
                                "payment_methods_reset",
                                "product_suggestions",
                                "product_variants",
                                "products",
                                "categories",
                                "services",
                                "chat_rooms",
                                "chat_canned_replies",
                                "support_settings",
                                "platform_stats",
                                "currencies",
                                "social_links",
                                "system_audit_logs",
                                "testimonials",
                                "site_announcements",
                                "notifications",
                                "security_events",
                                "user_sessions",
                                "groups",
                                "sites"
                            ]

                            for key in ordered_cleanup_keys:
                                if key in targets:
                                    if key == "provider_request_logs":
                                        c_resp = ProviderResponseLog.objects.all().delete()[0]
                                        c_err = ProviderErrorLog.objects.all().delete()[0]
                                        c_req = ProviderRequestLog.objects.all().delete()[0]
                                        deleted_counts["سجلات طلبات واستجابات المزودين"] = c_req + c_resp + c_err
                                    elif key == "provider_sync_logs":
                                        c = ProviderSyncLog.objects.all().delete()[0]
                                        deleted_counts["سجلات مزامنة المزودين"] = c
                                    elif key == "provider_price_history":
                                        c = ProviderPriceHistory.objects.all().delete()[0]
                                        deleted_counts["سجلات تاريخ أسعار المزودين"] = c
                                    elif key == "provider_orders":
                                        c1 = ProviderOrderStatus.objects.all().delete()[0]
                                        c2 = ProviderOrder.objects.all().delete()[0]
                                        deleted_counts["طلبات المزودين وحالاتها"] = c1 + c2
                                    elif key == "provider_catalog":
                                        c1 = ProviderMapping.objects.all().delete()[0]
                                        c2 = ProviderPrice.objects.all().delete()[0]
                                        c3 = ProviderProductParameter.objects.all().delete()[0]
                                        c4 = ProviderProduct.objects.all().delete()[0]
                                        c5 = ProviderCategory.objects.all().delete()[0]
                                        deleted_counts["كتالوج وأقسام المزودين"] = c1 + c2 + c3 + c4 + c5
                                    elif key == "provider_profiles":
                                        c = ProviderProfile.all_objects.all().delete()[0]
                                        deleted_counts["ملفات تعريف المزودين"] = c
                                    elif key == "activity_logs":
                                        c = ActivityLog.objects.all().delete()[0]
                                        deleted_counts["سجلات نشاط المستخدمين"] = c
                                    elif key == "admin_log_entries":
                                        c = LogEntry.objects.all().delete()[0]
                                        deleted_counts["سجلات إجراءات لوحة التحكم"] = c
                                    elif key == "moderation_logs":
                                        c = ModerationLog.objects.all().delete()[0]
                                        deleted_counts["سجلات الإشراف والحظر"] = c
                                    elif key == "api_transactions":
                                        c = APITransaction.objects.all().delete()[0]
                                        deleted_counts["سجلات عمليات الـ API"] = c
                                    elif key == "api_integrations":
                                        c = APIIntegration.objects.all().delete()[0]
                                        deleted_counts["تكاملات واجهات الـ API"] = c
                                    elif key == "kyc_requests":
                                        c = KYCRequest.objects.all().delete()[0]
                                        deleted_counts["طلبات التحقق من الهوية (KYC)"] = c
                                    elif key == "kyc_settings":
                                        c = KYCSettings.objects.all().delete()[0]
                                        deleted_counts["إعدادات التحقق KYC"] = c
                                    elif key == "push_subscriptions":
                                        c = PushSubscription.objects.all().delete()[0]
                                        deleted_counts["اشتراكات الإشعارات الفورية"] = c
                                    elif key == "notification_settings":
                                        c = NotificationSetting.objects.all().delete()[0]
                                        deleted_counts["إعدادات وتفضيلات الإشعارات"] = c
                                    elif key == "social_tokens":
                                        c = SocialToken.objects.all().delete()[0]
                                        deleted_counts["أكواد التطبيقات الاجتماعية"] = c
                                    elif key == "social_accounts":
                                        c = SocialAccount.objects.all().delete()[0]
                                        deleted_counts["حسابات تواصل اجتماعي"] = c
                                    elif key == "social_apps":
                                        c = SocialApp.objects.all().delete()[0]
                                        deleted_counts["تطبيقات اجتماعية"] = c
                                    elif key == "verification_tokens":
                                        c1 = EmailVerificationToken.objects.all().delete()[0]
                                        c2 = OTPToken.objects.all().delete()[0]
                                        deleted_counts["رموز التحقق و OTP"] = c1 + c2
                                    elif key == "email_addresses":
                                        EmailConfirmation.objects.all().delete()
                                        c = EmailAddress.objects.all().delete()[0]
                                        deleted_counts["عناوين البريد الإلكتروني"] = c
                                    elif key == "blacklisted_tokens":
                                        if BlacklistedToken:
                                            c = BlacklistedToken.objects.all().delete()[0]
                                            deleted_counts["رموز مميزة محظورة"] = c
                                    elif key == "outstanding_tokens":
                                        if OutstandingToken:
                                            c = OutstandingToken.objects.all().delete()[0]
                                            deleted_counts["رموز مميزة نشطة"] = c
                                    elif key == "coupons":
                                        c = Coupon.objects.all().delete()[0]
                                        deleted_counts["الكوبونات"] = c
                                    elif key == "invoices":
                                        c = Invoice.objects.all().delete()[0]
                                        deleted_counts["الفواتير"] = c
                                    elif key == "orders":
                                        ProviderOrderStatus.objects.all().delete()
                                        ProviderOrder.objects.all().delete()
                                        Invoice.objects.all().delete()
                                        c1 = OrderItem.objects.all().delete()[0]
                                        c2 = OrderLog.objects.all().delete()[0]
                                        c3 = Order.objects.all().delete()[0]
                                        deleted_counts["الطلبات والمبيعات"] = c1 + c2 + c3
                                    elif key == "payment_exchange_logs":
                                        c = PaymentMethodExchangeRateLog.objects.all().delete()[0]
                                        deleted_counts["سجلات أسعار صرف وسائل الدفع"] = c
                                    elif key == "payment_gateways":
                                        c = PaymentGatewayIntegration.objects.all().delete()[0]
                                        deleted_counts["إعدادات بوابات الدفع الإلكتروني"] = c
                                    elif key == "deposits":
                                        c = DepositRequest.objects.all().delete()[0]
                                        deleted_counts["طلبات الإيداع"] = c
                                    elif key == "withdrawals":
                                        c = WithdrawalRequest.objects.all().delete()[0]
                                        deleted_counts["طلبات السحب"] = c
                                    elif key == "ledger_entries":
                                        c = LedgerEntry.objects.all().delete()[0]
                                        deleted_counts["سجلات حركة المحفظة"] = c
                                    elif key == "wallet_transactions":
                                        c = WalletTransaction.objects.all().delete()[0]
                                        deleted_counts["العمليات المالية للمحافظ"] = c
                                    elif key == "balance_transfers":
                                        c = BalanceTransfer.objects.all().delete()[0]
                                        deleted_counts["تحويلات الأرصدة"] = c
                                    elif key == "recharge_cards":
                                        c = RechargeCard.objects.all().delete()[0]
                                        deleted_counts["بطاقات الشحن"] = c
                                    elif key == "wallets":
                                        LedgerEntry.objects.all().delete()
                                        WalletTransaction.objects.all().delete()
                                        c = Wallet.objects.all().delete()[0]
                                        deleted_counts["المحافظ"] = c
                                    elif key == "store_employees":
                                        c = StoreEmployee.objects.all().delete()[0]
                                        deleted_counts["موظفو المتاجر"] = c
                                    elif key == "store_pages":
                                        c = StorePage.objects.all().delete()[0]
                                        deleted_counts["صفحات المتاجر"] = c
                                    elif key == "store_settings":
                                        c = StoreSetting.objects.all().delete()[0]
                                        deleted_counts["إعدادات المتاجر"] = c
                                    elif key == "subscription_invoices":
                                        c = SubscriptionInvoice.objects.all().delete()[0]
                                        deleted_counts["فواتير اشتراكات المتاجر"] = c
                                    elif key == "store_templates":
                                        c = StoreTemplate.objects.all().delete()[0]
                                        deleted_counts["قوالب المتاجر"] = c
                                    elif key == "saas_audit_logs":
                                        c = SaaSAuditLog.objects.all().delete()[0]
                                        deleted_counts["سجلات تدقيق SaaS"] = c
                                    elif key == "stores":
                                        # 0. Global currencies fallback
                                        global_currencies = {c.code: c for c in Currency.all_objects.filter(store__isnull=True)}
                                        fallback_global = Currency.all_objects.filter(store__isnull=True, is_default=True).first() or Currency.all_objects.filter(store__isnull=True).first()
                                        if not fallback_global:
                                            fallback_global = Currency.objects.create(
                                                code="USD", name="الدولار الأمريكي", symbol="$",
                                                buy_rate=1.0, sell_rate=1.0, capital_rate=1.0,
                                                is_default=True, is_active=True, store=None
                                            )
                                            global_currencies["USD"] = fallback_global

                                        # 1. Clean all tenant financial records & logs protecting wallets or currencies
                                        LedgerEntry.objects.filter(wallet__store__isnull=False).delete()
                                        WalletTransaction.objects.filter(wallet__store__isnull=False).delete()
                                        BalanceTransfer.objects.filter(currency__store__isnull=False).delete()
                                        DepositRequest.objects.filter(store__isnull=False).delete()
                                        WithdrawalRequest.objects.filter(store__isnull=False).delete()
                                        RechargeCard.objects.filter(store__isnull=False).delete()
                                        SubscriptionInvoice.objects.filter(store__isnull=False).delete()
                                        OrderItem.objects.filter(order__store__isnull=False).delete()
                                        OrderLog.objects.filter(order__store__isnull=False).delete()
                                        ProviderOrderStatus.objects.filter(provider_order__local_order__store__isnull=False).delete()
                                        ProviderOrder.objects.filter(local_order__store__isnull=False).delete()
                                        Order.objects.filter(store__isnull=False).delete()

                                        # 2. Re-point or clear any Wallets pointing to tenant currencies
                                        Wallet.objects.filter(store__isnull=False).delete()
                                        for w in Wallet.objects.filter(currency__store__isnull=False):
                                            target_curr = global_currencies.get(w.currency.code, fallback_global)
                                            dup_wallet = Wallet.objects.filter(user=w.user, store=w.store, currency=target_curr).exclude(id=w.id).first()
                                            if dup_wallet:
                                                LedgerEntry.objects.filter(wallet=w).update(wallet=dup_wallet)
                                                WalletTransaction.objects.filter(wallet=w).update(wallet=dup_wallet)
                                                w.delete()
                                            else:
                                                w.currency = target_curr
                                                w.save(update_fields=['currency'])

                                        # 3. Re-point any remaining deposit/withdrawal/transfer records that might reference a tenant currency
                                        for dr in DepositRequest.objects.filter(currency__store__isnull=False):
                                            dr.currency = global_currencies.get(dr.currency.code, fallback_global)
                                            dr.save(update_fields=['currency'])
                                        for wr in WithdrawalRequest.objects.filter(currency__store__isnull=False):
                                            wr.currency = global_currencies.get(wr.currency.code, fallback_global)
                                            wr.save(update_fields=['currency'])
                                        for si in SubscriptionInvoice.objects.filter(currency__store__isnull=False):
                                            si.currency = global_currencies.get(si.currency.code, fallback_global)
                                            si.save(update_fields=['currency'])

                                        # 4. Safely delete all tenant currencies (now completely unreferenced)
                                        Currency.all_objects.filter(store__isnull=False).delete()

                                        # 5. Clean up store catalog, pages, settings, etc.
                                        ProductTierPrice.objects.filter(variant__product__store__isnull=False).delete()
                                        ProductUserPrice.objects.filter(variant__product__store__isnull=False).delete()
                                        ProductKey.objects.filter(variant__product__store__isnull=False).delete()
                                        ProductImage.objects.filter(product__store__isnull=False).delete()
                                        ProductVariant.objects.filter(product__store__isnull=False).delete()
                                        ProviderMapping.objects.filter(Q(local_product__store__isnull=False) | Q(local_variant__product__store__isnull=False)).delete()
                                        Product.objects.filter(store__isnull=False).delete()
                                        Category.objects.filter(store__isnull=False).delete()
                                        PaymentMethod.objects.filter(store__isnull=False).delete()
                                        StoreEmployee.objects.all().delete()
                                        StorePage.objects.all().delete()
                                        StoreSetting.objects.all().delete()
                                        StoreTemplate.objects.all().delete()
                                        SaaSAuditLog.objects.all().delete()
                                        ChatMessage.objects.filter(room__store__isnull=False).delete()
                                        ChatRoom.objects.filter(store__isnull=False).delete()
                                        SiteAnnouncement.objects.filter(store__isnull=False).delete()

                                        # 6. Clean up tenant users safely without violating unique email constraints
                                        main_emails = set(User.objects.filter(store__isnull=True).exclude(email='').values_list('email', flat=True))
                                        dup_users = User.objects.filter(store__isnull=False, email__in=main_emails)
                                        LedgerEntry.objects.filter(wallet__user__in=dup_users).delete()
                                        WalletTransaction.objects.filter(wallet__user__in=dup_users).delete()
                                        Wallet.objects.filter(user__in=dup_users).delete()
                                        dup_users.delete()

                                        main_phones = set(User.objects.filter(store__isnull=True).exclude(phone__in=['', None]).values_list('phone', flat=True))
                                        if main_phones:
                                            dup_phone_users = User.objects.filter(store__isnull=False, phone__in=main_phones)
                                            LedgerEntry.objects.filter(wallet__user__in=dup_phone_users).delete()
                                            WalletTransaction.objects.filter(wallet__user__in=dup_phone_users).delete()
                                            Wallet.objects.filter(user__in=dup_phone_users).delete()
                                            dup_phone_users.delete()

                                        non_admin_tenant = User.objects.filter(store__isnull=False).exclude(is_superuser=True).exclude(is_staff=True).exclude(role__in=[User.Role.SUPER_ADMIN, User.Role.ADMIN])
                                        LedgerEntry.objects.filter(wallet__user__in=non_admin_tenant).delete()
                                        WalletTransaction.objects.filter(wallet__user__in=non_admin_tenant).delete()
                                        Wallet.objects.filter(user__in=non_admin_tenant).delete()
                                        non_admin_tenant.delete()

                                        for u in User.objects.filter(store__isnull=False):
                                            if User.objects.filter(store__isnull=True, email=u.email).exists():
                                                u.delete()
                                            else:
                                                u.store = None
                                                u.save(update_fields=['store'])

                                        # 7. Finally delete Store instances
                                        c = Store.objects.all().delete()[0]
                                        deleted_counts["المتاجر"] = c
                                    elif key == "subscription_plans":
                                        SubscriptionInvoice.objects.all().delete()
                                        c = SubscriptionPlan.objects.all().delete()[0]
                                        deleted_counts["خطط اشتراكات SaaS"] = c
                                    elif key == "users":
                                        non_admins = User.objects.exclude(is_superuser=True).exclude(is_staff=True).exclude(role__in=[User.Role.SUPER_ADMIN, User.Role.ADMIN]).exclude(id=request.user.id)
                                        LedgerEntry.objects.filter(wallet__user__in=non_admins).delete()
                                        WalletTransaction.objects.filter(wallet__user__in=non_admins).delete()
                                        Wallet.objects.filter(user__in=non_admins).delete()
                                        DepositRequest.objects.filter(user__in=non_admins).delete()
                                        WithdrawalRequest.objects.filter(user__in=non_admins).delete()
                                        BalanceTransfer.objects.filter(Q(sender__in=non_admins) | Q(recipient__in=non_admins)).delete()
                                        OrderItem.objects.filter(order__customer__in=non_admins).delete()
                                        OrderLog.objects.filter(order__customer__in=non_admins).delete()
                                        Order.objects.filter(customer__in=non_admins).delete()
                                        c = non_admins.delete()[0]
                                        deleted_counts["المستخدمين (غير المدراء)"] = c
                                    elif key == "saas_admin_roles":
                                        c = SaaSAdminRole.objects.all().delete()[0]
                                        deleted_counts["أدوار SaaS الإدارية"] = c
                                    elif key == "saas_global_settings":
                                        c = SaaSGlobalSetting.objects.all().delete()[0]
                                        deleted_counts["إعدادات عامة SaaS"] = c
                                    elif key == "payment_methods":
                                        DepositRequest.objects.all().delete()
                                        WithdrawalRequest.objects.all().delete()
                                        c = PaymentMethod.objects.all().delete()[0]
                                        deleted_counts["وسائل الدفع"] = c
                                    elif key == "payment_methods_reset":
                                        PaymentMethod.objects.all().update(
                                            daily_deposit_usage=Decimal("0.00"),
                                            daily_withdrawal_usage=Decimal("0.00"),
                                            last_limit_reset=timezone.now()
                                        )
                                        User.objects.all().update(
                                            daily_deposit_usage=Decimal("0.00"),
                                            daily_withdrawal_usage=Decimal("0.00"),
                                            last_limit_reset=timezone.now()
                                        )
                                        deleted_counts["حدود الاستخدام اليومية"] = "تم التصفير"
                                    elif key == "product_suggestions":
                                        c = ProductSuggestion.objects.all().delete()[0]
                                        deleted_counts["اقتراحات المنتجات"] = c
                                    elif key == "product_variants":
                                        ProductTierPrice.objects.all().delete()
                                        ProductUserPrice.objects.all().delete()
                                        ProductKey.objects.all().delete()
                                        ProviderMapping.objects.all().delete()
                                        c = ProductVariant.objects.all().delete()[0]
                                        deleted_counts["باقات المنتجات"] = c
                                    elif key == "products":
                                        ProductTierPrice.objects.all().delete()
                                        ProductUserPrice.objects.all().delete()
                                        ProductKey.objects.all().delete()
                                        ProductImage.objects.all().delete()
                                        ProductVariant.objects.all().delete()
                                        ProviderMapping.objects.all().delete()
                                        c = Product.objects.all().delete()[0]
                                        deleted_counts["المنتجات"] = c
                                    elif key == "categories":
                                        c = Category.objects.all().delete()[0]
                                        deleted_counts["الأقسام والتصنيفات"] = c
                                    elif key == "services":
                                        ServiceField.objects.all().delete()
                                        c = Service.objects.all().delete()[0]
                                        deleted_counts["الخدمات"] = c
                                    elif key == "chat_rooms":
                                        ChatMessage.objects.all().delete()
                                        ChatCannedReply.objects.all().delete()
                                        c = ChatRoom.objects.all().delete()[0]
                                        deleted_counts["غرف محادثات الدعم"] = c
                                    elif key == "chat_canned_replies":
                                        c = ChatCannedReply.objects.all().delete()[0]
                                        deleted_counts["الردود الجاهزة"] = c
                                    elif key == "support_settings":
                                        c = SupportSettings.objects.all().delete()[0]
                                        deleted_counts["إعدادات الدعم الفني"] = c
                                    elif key == "platform_stats":
                                        c = PlatformStatistic.objects.all().delete()[0]
                                        deleted_counts["إحصائيات المنصة"] = c
                                    elif key == "currencies":
                                        DepositRequest.objects.all().delete()
                                        WithdrawalRequest.objects.all().delete()
                                        BalanceTransfer.objects.all().delete()
                                        RechargeCard.objects.all().delete()
                                        LedgerEntry.objects.all().delete()
                                        WalletTransaction.objects.all().delete()
                                        Wallet.objects.all().delete()
                                        SubscriptionInvoice.objects.all().delete()
                                        SubscriptionPlan.objects.all().delete()
                                        c = Currency.all_objects.all().delete()[0]
                                        def_curr = Currency.objects.create(
                                            code="USD", name="الدولار الأمريكي", symbol="$",
                                            buy_rate=1.0, sell_rate=1.0, capital_rate=1.0,
                                            is_default=True, is_active=True, store=None
                                        )
                                        Wallet.objects.get_or_create(user=request.user, store=None, defaults={"currency": def_curr})
                                        deleted_counts["العملات"] = c
                                    elif key == "social_links":
                                        c = SocialMediaLink.objects.all().delete()[0]
                                        deleted_counts["روابط التواصل الاجتماعي"] = c
                                    elif key == "system_audit_logs":
                                        c = SystemAuditLog.objects.all().delete()[0]
                                        deleted_counts["سجلات تدقيق النظام"] = c
                                    elif key == "testimonials":
                                        c = Testimonial.objects.all().delete()[0]
                                        deleted_counts["شهادات العملاء"] = c
                                    elif key == "site_announcements":
                                        c = SiteAnnouncement.objects.all().delete()[0]
                                        deleted_counts["ملاحظات شريط الموقع"] = c
                                    elif key == "notifications":
                                        c = Notification.objects.all().delete()[0]
                                        deleted_counts["الإشعارات"] = c
                                    elif key == "security_events":
                                        c = SecurityEvent.objects.all().delete()[0]
                                        deleted_counts["سجلات الأمان"] = c
                                    elif key == "user_sessions":
                                        c = UserSession.objects.all().delete()[0]
                                        deleted_counts["جلسات النشاط"] = c
                                    elif key == "groups":
                                        c = Group.objects.all().delete()[0]
                                        deleted_counts["المجموعات الإدارية"] = c
                                    elif key == "sites":
                                        c = Site.objects.all().delete()[0]
                                        from django.conf import settings
                                        site_id = getattr(settings, "SITE_ID", 1)
                                        Site.objects.create(id=site_id, domain="raqamiyatapp.com", name="Raqamiyat")
                                        deleted_counts["مواقع النظام"] = c

                    msg = "تم تصفير البيانات المختارة بنجاح: " + ", ".join([f"{k} ({v})" for k, v in deleted_counts.items()])
                    messages.success(request, msg)
                    return redirect("control_db_maintenance")
                except ProtectedError as e:
                    messages.error(request, f"لا يمكن حذف بعض البيانات لوجود ارتباطات محمية بها. تفاصيل الخطأ: {str(e)}")
                    return redirect("control_db_maintenance")
                except Exception as e:
                    logger.exception("Error during db maintenance: %s", e)
                    messages.error(request, f"حدث خطأ أثناء عملية التنظيف: {str(e)}")
                    return redirect("control_db_maintenance")

    # ============================================================
    # CALCULATE STATS: Store-specific for tenant, Platform-wide for admin
    # ============================================================
    if is_tenant:
        stats = {
            "users": User.objects.filter(store=store).count(),
            "security_events": 0,
            "user_sessions": 0,
            
            "categories": Category.objects.filter(store=store).count(),
            "products": Product.objects.filter(store=store).count(),
            "product_variants": ProductVariant.objects.filter(product__store=store).count(),
            
            "platform_stats": 0,
            "currencies": Currency.objects.filter(store=store).count(),
            "social_links": 0,
            "system_audit_logs": SystemAuditLog.objects.filter(actor__store=store).count(),
            "testimonials": Testimonial.objects.filter(user__store=store).count(),
            "site_announcements": SiteAnnouncement.objects.filter(store=store).count(),
            
            "notifications": Notification.objects.filter(user__store=store).count(),
            
            "orders": Order.objects.filter(store=store).count(),
            "invoices": Invoice.objects.filter(order__store=store).count(),
            "coupons": Coupon.objects.filter(store=store).count(),
            
            "deposits": DepositRequest.objects.filter(store=store).count(),
            "withdrawals": WithdrawalRequest.objects.filter(store=store).count(),
            "payment_methods": PaymentMethod.objects.filter(store=store).count(),
            
            "services": 0,
            
            "support_settings": 0,
            "chat_canned_replies": 0,
            "chat_rooms": ChatRoom.objects.filter(store=store).count(),
            
            "outstanding_tokens": 0,
            "blacklisted_tokens": 0,
            
            "wallets": Wallet.objects.filter(user__store=store).count(),
            "wallet_transactions": WalletTransaction.objects.filter(wallet__user__store=store).count(),
            "ledger_entries": LedgerEntry.objects.filter(wallet__user__store=store).count(),
            "balance_transfers": BalanceTransfer.objects.filter(sender__store=store).count(),
            "recharge_cards": RechargeCard.objects.filter(store=store).count(),
            
            "stores": 0,
            "store_settings": 0,
            "saas_global_settings": 0,
            "saas_admin_roles": 0,
            "subscription_plans": 0,
            "saas_audit_logs": 0,
            "store_pages": StorePage.objects.filter(store=store).count(),
            "subscription_invoices": SubscriptionInvoice.objects.filter(store=store).count(),
            "store_templates": 0,
            "store_employees": StoreEmployee.objects.filter(store=store).count(),
            
            "email_addresses": 0,
            "groups": 0,
            "sites": 0,
            
            "social_accounts": 0,
            "social_apps": 0,
            "social_tokens": 0,

            "provider_request_logs": 0,
            "provider_response_logs": 0,
            "provider_error_logs": 0,
            "provider_sync_logs": 0,
            "provider_price_history": 0,
            "provider_orders": 0,
            "provider_catalog": 0,
            "provider_categories": 0,
            "provider_profiles": 0,
            "activity_logs": 0,
            "admin_log_entries": 0,
            "api_transactions": 0,
            "kyc_requests": 0,
            "kyc_settings": 0,
            "push_subscriptions": 0,
            "notification_settings": 0,
            "moderation_logs": 0,
            "verification_tokens": 0,
            "product_suggestions": 0,
            "api_integrations": 0,
            "payment_exchange_logs": 0,
            "payment_gateways": 0,
        }
    else:
        with bypass_tenant_filter():
            stats = {
                "users": User.objects.count(),
                "security_events": SecurityEvent.objects.count(),
                "user_sessions": UserSession.objects.count(),
                
                "categories": Category.objects.count(),
                "products": Product.objects.count(),
                "product_variants": ProductVariant.objects.count(),
                "product_suggestions": ProductSuggestion.objects.count(),
                
                "platform_stats": PlatformStatistic.objects.count(),
                "currencies": Currency.objects.count(),
                "social_links": SocialMediaLink.objects.count(),
                "system_audit_logs": SystemAuditLog.objects.count(),
                "testimonials": Testimonial.objects.count(),
                "site_announcements": SiteAnnouncement.objects.count(),
                
                "notifications": Notification.objects.count(),
                "notification_settings": NotificationSetting.objects.count(),
                
                "orders": Order.objects.count(),
                "invoices": Invoice.objects.count(),
                "coupons": Coupon.objects.count(),
                
                "deposits": DepositRequest.objects.count(),
                "withdrawals": WithdrawalRequest.objects.count(),
                "payment_methods": PaymentMethod.objects.count(),
                "payment_exchange_logs": PaymentMethodExchangeRateLog.objects.count(),
                "payment_gateways": PaymentGatewayIntegration.objects.count(),
                
                "services": Service.objects.count(),
                
                "support_settings": SupportSettings.objects.count(),
                "chat_canned_replies": ChatCannedReply.objects.count(),
                "chat_rooms": ChatRoom.objects.count(),
                
                "outstanding_tokens": OutstandingToken.objects.count() if OutstandingToken else 0,
                "blacklisted_tokens": BlacklistedToken.objects.count() if BlacklistedToken else 0,
                
                "wallets": Wallet.objects.count(),
                "wallet_transactions": WalletTransaction.objects.count(),
                "ledger_entries": LedgerEntry.objects.count(),
                "balance_transfers": BalanceTransfer.objects.count(),
                "recharge_cards": RechargeCard.objects.count(),
                
                "stores": Store.objects.count(),
                "store_settings": StoreSetting.objects.count(),
                "saas_global_settings": SaaSGlobalSetting.objects.count(),
                "saas_admin_roles": SaaSAdminRole.objects.count(),
                "subscription_plans": SubscriptionPlan.objects.count(),
                "saas_audit_logs": SaaSAuditLog.objects.count(),
                "store_pages": StorePage.objects.count(),
                "subscription_invoices": SubscriptionInvoice.objects.count(),
                "store_templates": StoreTemplate.objects.count(),
                "store_employees": StoreEmployee.objects.count(),
                
                "email_addresses": EmailAddress.objects.count(),
                "groups": Group.objects.count(),
                "sites": Site.objects.count(),
                
                "social_accounts": SocialAccount.objects.count(),
                "social_apps": SocialApp.objects.count(),
                "social_tokens": SocialToken.objects.count(),

                "provider_request_logs": ProviderRequestLog.objects.count(),
                "provider_response_logs": ProviderResponseLog.objects.count(),
                "provider_error_logs": ProviderErrorLog.objects.count(),
                "provider_sync_logs": ProviderSyncLog.objects.count(),
                "provider_price_history": ProviderPriceHistory.objects.count(),
                "provider_orders": ProviderOrder.objects.count(),
                "provider_catalog": ProviderProduct.objects.count(),
                "provider_categories": ProviderCategory.objects.count(),
                "provider_profiles": ProviderProfile.all_objects.count(),
                "activity_logs": ActivityLog.objects.count(),
                "admin_log_entries": LogEntry.objects.count(),
                "moderation_logs": ModerationLog.objects.count(),
                "api_transactions": APITransaction.objects.count(),
                "api_integrations": APIIntegration.objects.count(),
                "kyc_requests": KYCRequest.objects.count(),
                "kyc_settings": KYCSettings.objects.count(),
                "push_subscriptions": PushSubscription.objects.count(),
                "verification_tokens": EmailVerificationToken.objects.count() + OTPToken.objects.count(),
            }
        
    return render(request, "site/control_db_maintenance.html", {
        "stats": stats,
        "is_tenant": is_tenant,
        "store": store,
    })

@admin_required
def control_geo_stats(request):
    from django.db.models import Count
    
    # 1. Country Stats
    country_stats = User.objects.exclude(last_country='').values('last_country').annotate(count=Count('id')).order_by('-count')
    total_users = User.objects.exclude(last_country='').count() or 1
    
    countries = []
    for c in country_stats:
        countries.append({
            "name": c['last_country'],
            "count": c['count'],
            "percent": round((c['count'] / total_users) * 100, 1)
        })
        
    # 2. City Stats
    city_stats = User.objects.exclude(last_city='').values('last_city', 'last_country').annotate(count=Count('id')).order_by('-count')[:20]
    
    return render(request, "site/control_geo_stats.html", {
        "countries": countries,
        "cities": city_stats,
        "total_users": total_users
    })

def export_financial_report_xlsx(ctx, filters):
    try:
        import openpyxl
        from openpyxl.styles import Font, Alignment, PatternFill, Border, Side
        from openpyxl.utils import get_column_letter
        from io import BytesIO

        wb = openpyxl.Workbook()
        # ... rest of export logic ...
    except Exception as e:
        logger.exception("Excel export failed")
        return HttpResponse(
            "خدمة تصدير Excel غير متوفرة حالياً (تأكد من تثبيت openpyxl). يرجى التواصل مع المسؤول.",
            status=503,
            content_type="text/plain; charset=utf-8"
        )

    # --- Sheet 1: الملخص المالي ---
    ws = wb.active
    ws.title = "الملخص المالي"
    ws.sheet_view.rightToLeft = True
    
    # Styles
    header_font = Font(name='Arial', bold=True, color="FFFFFF", size=12)
    header_fill = PatternFill(start_color="06b6d4", end_color="06b6d4", fill_type="solid")
    center_align = Alignment(horizontal="center", vertical="center")
    border = Border(left=Side(style='thin'), right=Side(style='thin'), top=Side(style='thin'), bottom=Side(style='thin'))

    # Branding & Header
    ws.merge_cells('A1:D1')
    ws['A1'] = "تقرير رقميات المالي - Raqamiyat Financial Report"
    ws['A1'].font = Font(bold=True, size=16)
    ws['A1'].alignment = center_align
    
    ws['A2'] = "تاريخ الاستخراج:"
    ws['B2'] = timezone.now().strftime("%Y-%m-%d %H:%M")
    
    ws['A3'] = "عملة التقرير:"
    ws['B3'] = ctx['kpis']['reporting_currency']

    # KPIs Section
    ws['A5'] = "المؤشر"
    ws['B5'] = "القيمة"
    for cell in ['A5', 'B5']:
        ws[cell].font = header_font
        ws[cell].fill = header_fill
        ws[cell].alignment = center_align

    kpis_data = [
        ("إجمالي الإيداعات", ctx['kpis']['total_deposits']),
        ("إجمالي السحوبات", ctx['kpis']['total_withdrawals']),
        ("صافي التدفق النقدي", ctx['kpis']['net_cashflow']),
        ("رسوم العمليات", ctx['kpis']['total_fees_earned']),
        ("أرباح المنتجات الصافية", ctx['kpis']['product_net_profit']),
        ("المقبوضات النقدية (Cash)", ctx['kpis']['total_cash_collections']),
        ("الديون المستحقة", ctx['kpis']['total_outstanding_debt']),
        ("التزامات المحافظ", ctx['kpis']['total_liabilities']),
    ]
    
    row = 6
    for label, val in kpis_data:
        ws.cell(row=row, column=1, value=label).border = border
        ws.cell(row=row, column=2, value=float(val or 0)).border = border
        ws.cell(row=row, column=2).number_format = '#,##0.00'
        row += 1

    # --- Sheet 2: الأداء والسيولة ---
    ws2 = wb.create_sheet("أداء وسائل الدفع")
    ws2.sheet_view.rightToLeft = True
    
    headers = ["الوسيلة", "حجم الإيداعات", "حجم السحوبات", "الصافي", "الرسوم", "الرصيد التقديري"]
    for col, h in enumerate(headers, 1):
        cell = ws2.cell(row=1, column=col, value=h)
        cell.font = header_font
        cell.fill = header_fill
        cell.alignment = center_align
        
    row = 2
    for pm in ctx['payment_performance']:
        ws2.cell(row=row, column=1, value=pm.get('name', 'N/A')).border = border
        ws2.cell(row=row, column=2, value=float(pm.get('deposits_volume', 0) or 0)).border = border
        ws2.cell(row=row, column=3, value=float(pm.get('withdrawals_volume', 0) or 0)).border = border
        ws2.cell(row=row, column=4, value=float(pm.get('net_movement', 0) or 0)).border = border
        ws2.cell(row=row, column=5, value=float(pm.get('fees_generated', 0) or 0)).border = border
        ws2.cell(row=row, column=6, value=float(pm.get('real_balance', 0) or 0)).border = border
        row += 1

    # Auto-adjust column widths
    for sheet in wb.worksheets:
        for column in sheet.columns:
            max_length = 0
            column_letter = get_column_letter(column[0].column)
            for cell in column:
                try:
                    if len(str(cell.value)) > max_length:
                        max_length = len(str(cell.value))
                except: pass
            sheet.column_dimensions[column_letter].width = max_length + 2

    output = BytesIO()
    wb.save(output)
    output.seek(0)
    
    response = HttpResponse(
        output.read(),
        content_type='application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    )
    response['Content-Disposition'] = f'attachment; filename="Raqamiyat_Financial_{timezone.now().strftime("%Y%m%d")}.xlsx"'
    return response
@support_required
def control_variant_create(request, product_pk): return redirect("control_product_edit", pk=product_pk)

@support_required
def control_reorder_product(request, pk):
    product = get_object_or_404(Product, pk=pk)
    direction = request.GET.get('direction')
    
    # Ensure all products have unique sort orders for reliable swapping
    # This is a one-time-per-call normalization to handle duplicates/zeros
    all_products = list(Product.objects.all().order_by('sort_order', 'id'))
    for i, p in enumerate(all_products):
        if p.sort_order != i:
            p.sort_order = i
            p.save(update_fields=['sort_order'])
    
    # Re-fetch after normalization
    product.refresh_from_db()
    
    if direction == 'up':
        other = Product.objects.filter(sort_order__lt=product.sort_order).order_by('-sort_order').first()
    elif direction == 'down':
        other = Product.objects.filter(sort_order__gt=product.sort_order).order_by('sort_order').first()
    else:
        return redirect('control_products_list')
    
    if other:
        # Swap
        p_order = product.sort_order
        o_order = other.sort_order
        product.sort_order = o_order
        other.sort_order = p_order
        product.save(update_fields=['sort_order'])
        other.save(update_fields=['sort_order'])
        
    return redirect('control_products_list')
@support_required
def control_variant_edit(request, pk): v = get_object_or_404(ProductVariant, pk=pk); return redirect("control_product_edit", pk=v.product.id)

def _render_legal_page(request, template_name, field_prefix, eyebrow, accent="#38bdf8"):
    from apps.common.legal_defaults import parse_legal_body_to_blocks
    from apps.common.models import LegalPolicyConfig

    store = getattr(request, "store", None)
    cfg = LegalPolicyConfig.get_settings(store=store)
    title = getattr(cfg, f"{field_prefix}_title", "") or ""
    subtitle = getattr(cfg, f"{field_prefix}_subtitle", "") or ""
    body = getattr(cfg, f"{field_prefix}_body", "") or ""
    blocks = parse_legal_body_to_blocks(body)
    return render(
        request,
        template_name,
        {
            "legal_cfg": cfg,
            "doc_title": title,
            "doc_subtitle": subtitle,
            "doc_eyebrow": eyebrow,
            "doc_accent": accent,
            "doc_blocks": blocks,
        },
    )


def about_us(request):
    return _render_legal_page(request, "site/about.html", "about_us", "البيانات التجارية والتعريف بالمتجر")


def terms_of_service(request):
    return _render_legal_page(request, "site/terms_of_service.html", "terms_of_service", "شروط البيع والاستخدام")


def refund_policy(request):
    return _render_legal_page(request, "site/refund_policy.html", "refund_policy", "الاستبدال والاسترجاع والضمان")


def contact_page(request):
    return render(request, "site/contact.html")


def privacy_policy(request):
    return _render_legal_page(request, "site/privacy_policy.html", "privacy_policy", "الخصوصية وسرية المعلومات")


def payment_security_policy(request):
    return render(request, "site/payment_security.html")


def delivery_policy(request):
    return _render_legal_page(request, "site/delivery_policy.html", "delivery_policy", "الشحن والتوصيل", accent="#10b981")


@admin_required
def control_legal_policies(request):
    from apps.common.legal_defaults import LEGAL_DEFAULTS
    from apps.common.models import LegalPolicyConfig

    store = getattr(request, "store", None)
    cfg = LegalPolicyConfig.get_settings(store=store)
    if request.method == "POST":
        action = (request.POST.get("action") or "save").strip()
        if action == "reset_defaults":
            for k, val in LEGAL_DEFAULTS.items():
                setattr(cfg, k, val)
            cfg.save()
            messages.success(request, "تمت استعادة النصوص والسياسات القانونية الافتراضية المعتمدة بنجاح.")
            return redirect("control_legal_policies")

        editable_fields = list(LEGAL_DEFAULTS.keys())
        for f in editable_fields:
            if f in request.POST:
                setattr(cfg, f, (request.POST.get(f) or "").strip())
        cfg.save()
        messages.success(request, "تم حفظ ونشر النصوص والسياسات القانونية على الموقع والتطبيق بنجاح.")
        return redirect("control_legal_policies")

    return render(request, "site/control_legal_policies.html", {"cfg": cfg})
def service_worker(request): return HttpResponse(open("apps/site/static/site/js/sw.js").read() if os.path.exists("apps/site/static/site/js/sw.js") else "", content_type="application/javascript")
def set_currency(request):
    ref = request.META.get("HTTP_REFERER", "")
    is_admin_ctx = bool(
        request.user.is_authenticated
        and (request.user.is_superuser or getattr(request.user, "is_platform_staff", False) or request.user.is_staff)
        and ("/control/" in ref or "/admin/" in ref)
    )
    if not is_admin_ctx:
        # Customer storefront is strictly SYP
        syp = Currency.all_objects.filter(code__iexact="SYP", is_active=True).first()
        if syp:
            request.session["preferred_currency_id"] = str(syp.id)
        if ref and _is_safe_redirect(ref, request):
            return redirect(ref)
        return redirect("home")

    val = request.GET.get("currency") or request.POST.get("currency")
    curr = None
    if val:
        # 1. Try by UUID on active tenant manager
        try:
            curr = Currency.objects.filter(id=val, is_active=True).first()
        except Exception:
            curr = None
        # 2. Try by Code on active tenant manager
        if not curr:
            curr = Currency.objects.filter(code__iexact=str(val).strip(), is_active=True).first()
        # 3. Fallback to all_objects (global currencies)
        if not curr:
            try:
                curr = Currency.all_objects.filter(id=val, is_active=True).first()
            except Exception:
                pass
            if not curr:
                curr = Currency.all_objects.filter(code__iexact=str(val).strip(), is_active=True).first()

    if curr:
        request.session["preferred_currency_id"] = str(curr.id)
        if request.user.is_authenticated:
            request.user.preferred_currency = curr
            request.user.save(update_fields=["preferred_currency"])
    ref = request.META.get('HTTP_REFERER', '')
    if ref and _is_safe_redirect(ref, request):
        return redirect(ref)
    return redirect('home')

@admin_required
def payment_methods_list(request):
    store = getattr(request, "store", None)
    try:
        from apps.payments.models import PaymentGatewayIntegration
        PaymentGatewayIntegration.sync_all_active_gateways()
    except Exception:
        pass
    if store:
        methods = PaymentMethod.all_objects.filter(store=store).select_related('gateway').order_by("display_order", "id")
    else:
        methods = PaymentMethod.all_objects.filter(store__isnull=True).select_related('gateway').order_by("display_order", "id")
    return render(request, "site/payment_methods_list.html", {"methods": methods, "is_tenant": bool(store)})

@admin_required
def payment_method_create(request):
    store = getattr(request, "store", None)
    form = PaymentMethodForm(request.POST or None, request.FILES or None)
    if request.method == "POST" and form.is_valid():
        pm = form.save(commit=False)
        pm.store = store
        pm.save()
        form.save_m2m()
        messages.success(request, "تمت إضافة وسيلة الدفع بنجاح.")
        return redirect("payment_methods_list")
    return render(request, "site/payment_method_builder.html", {"form": form, "is_tenant": bool(store)})

@admin_required
def payment_method_edit(request, pk):
    store = getattr(request, "store", None)
    if store:
        method = get_object_or_404(PaymentMethod, pk=pk, store=store)
    else:
        method = get_object_or_404(PaymentMethod, pk=pk, store__isnull=True)
    old_rate = method.capital_exchange_rate
    form = PaymentMethodForm(request.POST or None, request.FILES or None, instance=method)
    if request.method == "POST" and form.is_valid():
        saved_method = form.save(commit=False)
        saved_method.store = store
        saved_method.save()
        form.save_m2m()
        if saved_method.capital_exchange_rate != old_rate:
            from apps.payments.models import PaymentMethodExchangeRateLog
            PaymentMethodExchangeRateLog.objects.create(
                payment_method=saved_method,
                old_rate=old_rate,
                new_rate=saved_method.capital_exchange_rate,
                changed_by=request.user,
                reason="Admin Manual Update"
            )
        messages.success(request, "تم تحديث وسيلة الدفع بنجاح.")
        return redirect("payment_methods_list")
    return render(request, "site/payment_method_builder.html", {"form": form, "method": method, "is_tenant": bool(store)})


@admin_required
def payment_gateway_integrations_list(request):
    store = getattr(request, "store", None)
    if store:
        gateways = PaymentGatewayIntegration.all_objects.filter(store=store)
    else:
        gateways = PaymentGatewayIntegration.all_objects.filter(store__isnull=True)
    is_platform_owner = request.user.is_superuser or getattr(request.user, "role", None) in ("super_admin", "admin")
    return render(request, "site/payment_gateway_integrations_list.html", {
        "gateways": gateways,
        "is_tenant": bool(store),
        "can_manage_gateways": is_platform_owner or not store,
    })


@admin_required
def payment_gateway_integration_create(request):
    store = getattr(request, "store", None)
    is_platform_owner = request.user.is_superuser or getattr(request.user, "role", None) in ("super_admin", "admin")
    if store and not is_platform_owner:
        messages.error(request, "إدارة وتفعيل بوابات الدفع الإلكترونية متاحة لمالك منصة رقميات فقط.")
        return redirect("payment_gateway_integrations_list")
    form = PaymentGatewayIntegrationForm(request.POST or None, request.FILES or None)
    if request.method == "POST" and form.is_valid():
        gateway = form.save(commit=False)
        gateway.store = store
        gateway.save()
        try:
            gateway.sync_payment_method()
        except Exception:
            pass
        messages.success(request, "تم حفظ بوابة دفع API ومزامنتها مع وسائل الدفع بنجاح.")
        return redirect("payment_gateway_integrations_list")
    return render(request, "site/payment_gateway_integration_form.html", {"form": form, "title": "إضافة بوابة دفع API"})


@admin_required
def payment_gateway_integration_edit(request, pk):
    store = getattr(request, "store", None)
    is_platform_owner = request.user.is_superuser or getattr(request.user, "role", None) in ("super_admin", "admin")
    if store and not is_platform_owner:
        messages.error(request, "تعديل إعدادات بوابات الدفع الإلكترونية متاح لمالك منصة رقميات فقط.")
        return redirect("payment_gateway_integrations_list")
    qs = PaymentGatewayIntegration.all_objects.filter(store=store) if store else PaymentGatewayIntegration.all_objects.filter(store__isnull=True)
    gateway = get_object_or_404(qs, pk=pk)
    form = PaymentGatewayIntegrationForm(request.POST or None, request.FILES or None, instance=gateway)
    if request.method == "POST":
        if form.is_valid():
            gateway = form.save()
            # Keep any duplicate platform ShamCash rows synchronized so old keys/domains never linger
            if gateway.provider == PaymentGatewayIntegration.Provider.SHAM_CASH and gateway.store_id is None:
                for dup in PaymentGatewayIntegration.all_objects.filter(
                    provider=PaymentGatewayIntegration.Provider.SHAM_CASH,
                    store__isnull=True,
                ).exclude(pk=gateway.pk):
                    dup_settings = dict(dup.settings) if isinstance(dup.settings, dict) else {}
                    dup_settings.pop("agent_key", None)
                    dup_settings.pop("secret_key", None)
                    PaymentGatewayIntegration.all_objects.filter(pk=dup.pk).update(
                        mode=gateway.mode,
                        base_url=gateway.base_url,
                        api_key=gateway.api_key,
                        api_secret=gateway.api_secret,
                        is_active=gateway.is_active,
                        is_coming_soon=gateway.is_coming_soon,
                        is_maintenance_mode=gateway.is_maintenance_mode,
                        settings=dup_settings,
                    )
            try:
                gateway.sync_payment_method()
            except Exception:
                pass
            messages.success(request, "تم تحديث بوابة دفع API ومزامنة المفاتيح والرابط بنجاح.")
            return redirect("payment_gateway_integrations_list")
        else:
            messages.error(request, "تعذر حفظ الإعدادات. يرجى مراجعة الحقول الموضحة أدناه.")
    return render(request, "site/payment_gateway_integration_form.html", {"form": form, "gateway": gateway, "title": "تعديل بوابة دفع API"})


@admin_required
def payment_gateway_integration_toggle_status(request, pk):
    if request.method != "POST":
        return redirect("payment_gateway_integrations_list")
    store = getattr(request, "store", None)
    is_platform_owner = request.user.is_superuser or getattr(request.user, "role", None) in ("super_admin", "admin")
    if store and not is_platform_owner:
        messages.error(request, "تعديل حالة بوابات الدفع متاح لمالك منصة رقميات فقط.")
        return redirect("payment_gateway_integrations_list")

    qs = PaymentGatewayIntegration.all_objects.filter(store=store) if store else PaymentGatewayIntegration.all_objects.filter(store__isnull=True)
    gateway = get_object_or_404(qs, pk=pk)
    flag = (request.POST.get("flag") or "").strip().lower()

    if flag == "coming_soon":
        gateway.is_coming_soon = not gateway.is_coming_soon
        gateway.save(update_fields=["is_coming_soon", "updated_at"])
        state_lbl = "تفعيل وضع (قريباً)" if gateway.is_coming_soon else "إلغاء وضع (قريباً)"
    elif flag == "maintenance":
        gateway.is_maintenance_mode = not gateway.is_maintenance_mode
        gateway.save(update_fields=["is_maintenance_mode", "updated_at"])
        state_lbl = "تفعيل وضع (قيد الصيانة)" if gateway.is_maintenance_mode else "إلغاء وضع (قيد الصيانة)"
    else:
        return redirect("payment_gateway_integrations_list")

    if gateway.provider == PaymentGatewayIntegration.Provider.SHAM_CASH and gateway.store_id is None:
        PaymentGatewayIntegration.all_objects.filter(
            provider=PaymentGatewayIntegration.Provider.SHAM_CASH,
            store__isnull=True,
        ).exclude(pk=gateway.pk).update(
            is_coming_soon=gateway.is_coming_soon,
            is_maintenance_mode=gateway.is_maintenance_mode,
        )
    try:
        gateway.sync_payment_method()
    except Exception:
        pass

    messages.success(request, f"تم {state_lbl} لبوابة ({gateway.name}) بنجاح.")
    return redirect("payment_gateway_integrations_list")


@admin_required
def payment_gateway_integration_delete(request, pk):
    store = getattr(request, "store", None)
    qs = PaymentGatewayIntegration.objects.filter(store=store) if store else PaymentGatewayIntegration.objects.all()
    gateway = get_object_or_404(qs, pk=pk)
    # Deactivate or clean up associated payment methods
    for pm in PaymentMethod.all_objects.filter(gateway=gateway):
        if pm.deposits.exists():
            pm.is_active = False
            pm.gateway = None
            pm.save(update_fields=["is_active", "gateway"])
        else:
            pm.delete()
    gateway.delete()
    messages.success(request, "تم حذف بوابة دفع API.")
    return redirect("payment_gateway_integrations_list")

@login_required
def site_notification_settings(request):
    from apps.site.forms import UserPrivacyForm
    obj, _ = NotificationSetting.objects.get_or_create(user=request.user)
    form = NotificationSettingForm(request.POST or None, instance=obj, is_staff=request.user.is_platform_staff)
    privacy_form = UserPrivacyForm(request.POST or None, instance=request.user)
    
    if request.method == "POST":
        if "notification_settings" in request.POST and form.is_valid():
            form.save()
            messages.success(request, "تم حفظ إعدادات الإشعارات بنجاح.")
            return redirect("notification_settings")
        elif "privacy_settings" in request.POST and privacy_form.is_valid():
            privacy_form.save()
            messages.success(request, "تم تحديث إعدادات الخصوصية بنجاح.")
            return redirect("notification_settings")
            
    return render(request, "site/v3/v3_notification_settings.html", {
        "form": form,
        "privacy_form": privacy_form
    })

@login_required
def site_product_suggestion(request):
    form = ProductSuggestionForm(request.POST or None)
    if request.method == "POST":
        if form.is_valid():
            suggestion = form.save(commit=False)
            suggestion.user = request.user
            suggestion.store = getattr(request, "store", None)
            suggestion.save()
            
            # Support AJAX form submission
            if request.headers.get('x-requested-with') == 'XMLHttpRequest':
                return JsonResponse({"status": "success", "message": "تم إرسال اقتراحك بنجاح."})
                
            messages.success(request, "تم إرسال اقتراحك بنجاح. سنقوم بمراجعته والرد عليك قريباً.")
            return redirect("dashboard")
        else:
            # Support AJAX form validation errors
            if request.headers.get('x-requested-with') == 'XMLHttpRequest':
                return JsonResponse({"status": "error", "message": "يرجى التحقق من الحقول المدخلة وصحتها.", "errors": form.errors.get_json_data()}, status=400)
    
    user_suggestions = ProductSuggestion.objects.filter(user=request.user)
    return render(request, "site/product_suggestion_form.html", {"form": form, "suggestions": user_suggestions})

@support_required
def control_product_suggestions_list(request):
    status_filter = request.GET.get('status')
    suggestions = ProductSuggestion.objects.all().select_related('user')
    if status_filter:
        suggestions = suggestions.filter(status=status_filter)
    
    return render(request, "site/control_product_suggestions_list.html", {
        "suggestions": suggestions,
        "status_filter": status_filter
    })

@support_required
def control_product_suggestion_detail(request, pk):
    suggestion = get_object_or_404(ProductSuggestion, pk=pk)
    if request.method == "POST":
        action = request.POST.get("action")
        notes = request.POST.get("admin_notes", "")
        
        if action == "approve":
            suggestion.status = ProductSuggestion.Status.APPROVED
        elif action == "reject":
            suggestion.status = ProductSuggestion.Status.REJECTED
        elif action == "implement":
            suggestion.status = ProductSuggestion.Status.IMPLEMENTED
            
        suggestion.admin_notes = notes
        suggestion.save()
        messages.success(request, "تم تحديث حالة الاقتراح.")
        return redirect("control_product_suggestions_list")
        
    return render(request, "site/control_product_suggestion_detail.html", {"suggestion": suggestion})


@admin_required
def control_recharge_cards(request):
    from apps.wallets.models import RechargeCard
    from apps.catalog.models import ProductVariant, ProductKey
    from django.core.paginator import Paginator
    from django.db.models import Q
    
    if request.method == "POST":
        action = request.POST.get("action")
        if action == "copy_to_variant":
            codes_list = request.POST.getlist("codes")
            variant_id = request.POST.get("variant_id")
            if not codes_list or not variant_id:
                messages.error(request, "يرجى اختيار الأكواد وباقة المنتج المستهدفة.")
            else:
                variant = get_object_or_404(ProductVariant, id=variant_id)
                added_count = 0
                for code in codes_list:
                    if not ProductKey.objects.filter(variant=variant, key_code=code).exists():
                        ProductKey.objects.create(variant=variant, key_code=code)
                        added_count += 1
                messages.success(request, f"تم نسخ {added_count} كود بنجاح كأكواد تسليم تلقائي للباقة: {variant.product.name} - {variant.name}")
            return redirect("control_recharge_cards")

    qs = RechargeCard.objects.all().select_related("currency", "created_by", "redeemed_by", "order")
    
    q = request.GET.get("q", "").strip()
    if q:
        qs = qs.filter(
            Q(code__icontains=q) |
            Q(created_by__email__icontains=q) |
            Q(redeemed_by__email__icontains=q) |
            Q(created_by__uid__iexact=q) |
            Q(redeemed_by__uid__iexact=q)
        )
        
    status_filter = request.GET.get("status", "").strip()
    if status_filter:
        qs = qs.filter(status=status_filter)
        
    amount_filter = request.GET.get("amount", "").strip()
    if amount_filter:
        try:
            qs = qs.filter(amount=Decimal(amount_filter))
        except:
            pass
            
    date_from = request.GET.get("date_from", "").strip()
    if date_from:
        try:
            qs = qs.filter(created_at__date__gte=date_from)
        except:
            pass
            
    date_to = request.GET.get("date_to", "").strip()
    if date_to:
        try:
            qs = qs.filter(created_at__date__lte=date_to)
        except:
            pass
            
    sort_filter = request.GET.get("sort", "-created_at").strip()
    if sort_filter in ["created_at", "-created_at", "amount", "-amount"]:
        qs = qs.order_by(sort_filter)
    else:
        qs = qs.order_by("-created_at")
        
    paginator = Paginator(qs, 50)
    page_number = request.GET.get("page")
    page_obj = paginator.get_page(page_number)
    
    active_variants = ProductVariant.objects.filter(is_active=True, product__is_active=True, delivery_type='keys').select_related('product').order_by('product__name', 'name')

    return render(request, "site/control_recharge_cards.html", {
        "page_obj": page_obj,
        "query": q,
        "status_filter": status_filter,
        "amount_filter": amount_filter,
        "date_from": date_from,
        "date_to": date_to,
        "sort_filter": sort_filter,
        "status_choices": RechargeCard.Status.choices,
        "active_variants": active_variants
    })


@admin_required
def control_recharge_cards_generate(request):
    from apps.wallets.models import RechargeCard
    from apps.common.models import Currency
    from apps.catalog.models import ProductVariant, ProductKey
    from decimal import Decimal
    import secrets
    
    currencies = Currency.objects.filter(is_active=True)
    active_variants = ProductVariant.objects.filter(is_active=True, product__is_active=True, delivery_type='keys').select_related('product').order_by('product__name', 'name')
    
    if request.method == "POST":
        amount_str = request.POST.get("amount", "0")
        currency_id = request.POST.get("currency")
        count_str = request.POST.get("count", "1")
        variant_id = request.POST.get("variant_id")
        
        try:
            amount = Decimal(amount_str)
            if amount <= 0:
                raise ValueError()
        except:
            messages.error(request, "يرجى إدخل قيمة شحن صحيحة أكبر من صفر.")
            return redirect("control_recharge_cards_generate")
            
        currency = get_object_or_404(Currency, id=currency_id, is_active=True)
        
        try:
            count = int(count_str)
            if count <= 0 or count > 500:
                raise ValueError()
        except:
            messages.error(request, "يرجى إدخال عدد بطاقات صحيح (بين 1 و 500).")
            return redirect("control_recharge_cards_generate")
            
        target_variant = None
        if variant_id:
            target_variant = get_object_or_404(ProductVariant, id=variant_id)
            
        created_count = 0
        keys_added = 0
        for _ in range(count):
            code = f"RC-{secrets.token_hex(4).upper()}-{secrets.token_hex(4).upper()}"
            while RechargeCard.objects.filter(code=code).exists():
                code = f"RC-{secrets.token_hex(4).upper()}-{secrets.token_hex(4).upper()}"
                
            RechargeCard.objects.create(
                code=code,
                amount=amount,
                currency=currency,
                created_by=request.user,
                status=RechargeCard.Status.ACTIVE,
                store=getattr(request, "store", None)
            )
            created_count += 1
            
            if target_variant:
                ProductKey.objects.create(variant=target_variant, key_code=code)
                keys_added += 1
            
        msg = f"تم إنشاء {created_count} بطاقة شحن بنجاح بقيمة {amount} {currency.code} للبطاقة الواحدة."
        if target_variant:
            msg += f" وتم نسخ {keys_added} كود تلقائياً كأكواد تسليم تلقائي للباقة: {target_variant.product.name} - {target_variant.name}."
            
        messages.success(request, msg)
        return redirect("control_recharge_cards")
        
    return render(request, "site/control_recharge_card_generate.html", {
        "currencies": currencies,
        "active_variants": active_variants
    })


@admin_required
def control_recharge_card_cancel(request, pk):
    from apps.wallets.models import RechargeCard
    
    card = get_object_or_404(RechargeCard, pk=pk)
    if request.method == "POST":
        if card.status == RechargeCard.Status.ACTIVE:
            card.status = RechargeCard.Status.CANCELLED
            card.save()
            messages.success(request, f"تم إلغاء بطاقة الشحن ({card.code}) بنجاح.")
        else:
            messages.error(request, "لا يمكن إلغاء هذه البطاقة لأنها ليست نشطة.")
            
    return redirect("control_recharge_cards")


@login_required
def recharge_wallet(request):
    from apps.common.models import SiteFeatureFlag
    if not SiteFeatureFlag.is_feature_enabled("feature_recharge_cards", store=getattr(request, "store", None)):
        messages.error(request, "⚠️ خدمة شحن الرصيد عبر البطاقات غير مفعلة حالياً.")
        return redirect("dashboard_wallet")

    from apps.wallets.models import RechargeCard
    from apps.wallets.services import credit_wallet, WalletError, get_or_create_wallet
    from django.db import transaction
    from django.utils import timezone
    
    if request.method == "POST":
        code_input = request.POST.get("recharge_code", "").strip().upper()
        if not code_input:
            messages.error(request, "يرجى إدخال رمز الشحن.")
            return redirect("dashboard_wallet")
            
        card = RechargeCard.objects.filter(code=code_input).first()
        if not card or card.status != RechargeCard.Status.ACTIVE:
            messages.error(request, "رمز الشحن غير صحيح، أو تم استخدامه، أو ملغى.")
            return redirect("dashboard_wallet")
            
        try:
            with transaction.atomic():
                card = RechargeCard.objects.select_for_update().get(id=card.id)
                if card.status != RechargeCard.Status.ACTIVE:
                    raise WalletError("البطاقة لم تعد صالحة للاستخدام.")
                    
                wallet = get_or_create_wallet(request.user)
                
                credited_amount = card.amount
                if card.currency != wallet.currency:
                    base_val = card.currency.to_base(card.amount, operation="deposit")
                    credited_amount = wallet.currency.from_base(base_val, operation="deposit")
                    
                credit_wallet(
                    wallet_id=wallet.id,
                    amount=credited_amount,
                    reference=f"recharge:{card.id}",
                    description=f"شحن بطاقة رصيد رقم {card.code}",
                    created_by=request.user,
                    metadata={
                        "source_amount": str(card.amount),
                        "source_currency": card.currency.code,
                        "recharge_card_code": card.code
                    },
                    source="recharge_card",
                    reason="شحن بطاقة رصيد"
                )
                
                card.status = RechargeCard.Status.REDEEMED
                card.redeemed_by = request.user
                card.redeemed_at = timezone.now()
                card.save()
                
                if card.currency != wallet.currency:
                    msg = f"تم شحن محفظتك بنجاح بقيمة {credited_amount:.2f} {wallet.currency.code} (ما يعادل {card.amount:.2f} {card.currency.code})."
                else:
                    msg = f"تم شحن محفظتك بنجاح بقيمة {card.amount:.2f} {card.currency.code}."
                messages.success(request, msg)
                
        except Exception as e:
            messages.error(request, f"فشل شحن الرصيد: {str(e)}")
            
    return redirect("dashboard_wallet")


def sso_transfer_view(request):
    active_store = getattr(request, "store", None)
    from django.contrib.auth import login, get_user_model
    from django.core import signing
    from django.http import HttpResponseBadRequest
    from urllib.parse import urlparse, urlunparse, quote
    from django.contrib import messages
    from django.shortcuts import redirect
    from apps.wallets.services import get_or_create_wallet

    User = get_user_model()
    token = request.GET.get("token")
    next_url = request.GET.get("next")

    # 1. If a token is provided, log the user in
    if token:
        try:
            user_id = signing.loads(token, max_age=300)
            sso_user = User.all_objects.get(pk=user_id)

            user_to_login = sso_user

            if active_store:
                # Check if there is already a tenant-specific user record with this email
                tenant_user = User.all_objects.filter(email__iexact=sso_user.email, store=active_store).first()
                if tenant_user:
                    user_to_login = tenant_user
                else:
                    # If user is not the owner and not an admin/staff, create a tenant-specific user record
                    is_owner = (active_store.owner_id == sso_user.pk)
                    is_admin = sso_user.is_superuser or sso_user.is_staff or sso_user.role in ["super_admin", "admin"]
                    if not is_owner and not is_admin:
                        # Create a new isolated user record for this store
                        from django.utils.crypto import get_random_string
                        tenant_user = User.objects.create_user(
                            email=sso_user.email,
                            username=sso_user.email,
                            password=get_random_string(32),
                            first_name=sso_user.first_name,
                            last_name=sso_user.last_name,
                            phone=sso_user.phone,
                            store=active_store,
                            role=sso_user.role,
                            preferred_language=sso_user.preferred_language,
                            email_verified=True,
                            is_active=True
                        )
                        get_or_create_wallet(tenant_user)
                        user_to_login = tenant_user

                # Verify if user_to_login belongs to this store
                from apps.stores.models import StoreEmployee
                is_store_member = False
                
                # Check roles that are allowed everywhere
                if user_to_login.is_superuser or user_to_login.is_staff or getattr(user_to_login, "role", None) in ["super_admin", "admin"]:
                    is_store_member = True
                else:
                    is_store_member = (
                        user_to_login.store_id == active_store.pk
                        or active_store.owner_id == user_to_login.pk
                        or StoreEmployee.objects.filter(store=active_store, user=user_to_login).exists()
                    )
                
                if not is_store_member:
                    messages.error(request, "هذا الحساب غير مرتبط بهذا المتجر.")
                    return redirect("site_login")
            else:
                # Main platform: ensure user has a main platform user record so TenantMiddleware won't reject them
                if getattr(sso_user, 'store_id', None) is not None:
                    main_user = User.all_objects.filter(email__iexact=sso_user.email, store__isnull=True).first()
                    if main_user:
                        user_to_login = main_user
                    else:
                        from django.utils.crypto import get_random_string
                        main_user = User.objects.create_user(
                            email=sso_user.email,
                            username=sso_user.email,
                            password=get_random_string(32),
                            first_name=sso_user.first_name,
                            last_name=sso_user.last_name,
                            phone=sso_user.phone,
                            store=None,
                            role=sso_user.role,
                            preferred_language=sso_user.preferred_language,
                            email_verified=True,
                            is_active=True
                        )
                        get_or_create_wallet(main_user)
                        user_to_login = main_user

            user_to_login.backend = "apps.stores.auth_backend.TenantModelBackend"
            login(request, user_to_login)

            messages.success(request, "تم تسجيل الدخول بنجاح.")
            if not next_url or next_url in ["/auth/login/", "/auth/register/"]:
                next_url = "/dashboard/"
            else:
                parsed_next = urlparse(next_url)
                if parsed_next.netloc:
                    if parsed_next.netloc == request.get_host():
                        next_url = parsed_next.path
                        if parsed_next.query:
                            next_url += f"?{parsed_next.query}"
                    else:
                        next_url = "/dashboard/"
            return redirect(next_url)
        except (signing.SignatureExpired, signing.BadSignature, User.DoesNotExist) as e:
            messages.error(request, "رابط تسجيل الدخول غير صالح أو منتهي الصلاحية. يرجى المحاولة مرة أخرى.")
            return redirect("site_login")

    # 2. If user is authenticated, handle cross-domain redirect with a token
    if request.user.is_authenticated:
        if not next_url:
            return redirect("/dashboard/")

        parsed = urlparse(next_url)
        if parsed.netloc and parsed.netloc != request.get_host():
            token = signing.dumps(request.user.id)
            callback_path = "/auth/sso-callback/"
            target_path = parsed.path
            if parsed.query:
                target_path += f"?{parsed.query}"

            scheme = parsed.scheme or ("https" if ("raqamiyatapp.com" in parsed.netloc or request.is_secure()) else "http")
            sso_url = urlunparse((
                scheme,
                parsed.netloc,
                callback_path,
                "",
                f"token={token}&next={quote(target_path or '/dashboard/')}",
                ""
            ))

            # If transferring from main platform to a tenant store, check if user should stay logged into main site
            # Regular customers signing in to a sub-store must NOT retain an active session on the main platform
            is_owner = False
            if hasattr(request.user, "owned_stores"):
                from apps.common.tenant_utils import bypass_tenant_filter
                with bypass_tenant_filter():
                    is_owner = request.user.owned_stores.exists()
            is_admin = request.user.is_superuser or request.user.is_staff or getattr(request.user, "role", None) in ["super_admin", "admin"]

            should_logout = not is_owner and not is_admin
            if should_logout:
                from django.contrib.auth import logout
                logout(request)

            response = redirect(sso_url)
            if should_logout:
                from django.conf import settings
                response.delete_cookie(settings.SESSION_COOKIE_NAME, path="/")

            return response
        else:
            return redirect(next_url)

    # 3. If user is not authenticated, redirect to login page
    if active_store:
        from django.conf import settings
        platform_url = getattr(settings, "SITE_URL", "https://raqamiyatapp.com")
        current_absolute_uri = request.build_absolute_uri(next_url or "/dashboard/")
        callback_with_next = f"{platform_url}/auth/sso-callback/?store_id={active_store.pk}&subdomain={active_store.subdomain}&next={quote(current_absolute_uri)}"
        sso_login_url = f"{platform_url}/accounts/google/login/?store_id={active_store.pk}&subdomain={active_store.subdomain}&next={quote(callback_with_next)}"
        return redirect(sso_login_url)
    else:
        return redirect("site_login")


@support_required
def control_apicontrol_dashboard(request):
    from decimal import Decimal
    from apps.providers.models import ProviderProfile, ProviderProduct, ProviderCategory
    from services.provider.manager import ProviderManager
    from django.conf import settings
    from django.contrib import messages
    from urllib.parse import quote
    from apps.catalog.models import Product, ProductVariant, APIIntegration
    
    from django.db.models import Q
    store = getattr(request, "store", None)
    from apps.common.tenant_utils import bypass_tenant_filter
    
    if not store:
        with bypass_tenant_filter():
            # Ensure any existing Alkasr VIP integration name is renamed to "رقميات" and set providers correctly
            APIIntegration.all_objects.filter(name__in=["Alkasr VIP", "الكسر VIP", "الكاسر VIP", "ramiqassas2002@gmail.com"]).update(name="رقميات", provider="alkasr")
            APIIntegration.all_objects.filter(base_url__icontains="alkasr").update(provider="alkasr")
            APIIntegration.all_objects.filter(base_url__icontains="tafa3olcard").update(provider="tafa3olcard")
            APIIntegration.all_objects.filter(name__icontains="تفاعل").update(provider="tafa3olcard")

            ProviderProfile.all_objects.filter(provider_name__in=["Alkasr VIP", "الكسر VIP", "الكاسر VIP", "ramiqassas2002@gmail.com"]).update(provider_name="رقميات")
            ProviderProfile.all_objects.filter(base_url__icontains="alkasr").update(provider_name="رقميات")

        active_integrations = list(APIIntegration.objects.filter(store__isnull=True, is_active=True))
        if not active_integrations and not ProviderProfile.all_objects.filter(store__isnull=True).exists():
            default_integ, _ = APIIntegration.objects.get_or_create(
                store=None,
                provider="alkasr",
                defaults={
                    "name": "رقميات",
                    "base_url": "https://api.alkasr-vip.com/client/api",
                    "api_token": "DEFAULT_TOKEN",
                    "is_active": True,
                }
            )
            active_integrations = [default_integ]
    else:
        # In a tenant sub-store:
        # Automatically ensure default Raqamiyat integration exists for this tenant store!
        tier_margins = store.tier_margins or {"customer": 15.0, "dealer": 10.0, "vip": 5.0}
        default_integ, _ = APIIntegration.objects.get_or_create(
            store=store,
            provider="raqamiyat",
            defaults={
                "name": "رقميات (المتجر الأساسي)",
                "base_url": getattr(settings, "SITE_URL", "https://raqamiyatapp.com"),
                "api_token": "INTERNAL_PLATFORM",
                "is_active": True,
                "allow_sub_stores": False,
            }
        )
        active_integrations = list(APIIntegration.objects.filter(store=store, is_active=True))

    # Get selected integration ID from GET or POST request
    integration_id = request.POST.get("integration_id") or request.GET.get("integration_id")
    integration = None
    if integration_id:
        integration = next((i for i in active_integrations if str(i.id) == str(integration_id)), None)
    if not integration and active_integrations:
        integration = active_integrations[0]
        
    # Bridge APIIntegration to ProviderProfile
    profile_obj = None
    is_alkasr = False
    is_tafa3ol = False
    is_raqamiyat = False
    if integration:
        is_raqamiyat = getattr(integration, 'provider', '') == "raqamiyat" or (store and "رقميات" in (integration.name or ""))
        is_alkasr = not is_raqamiyat and ("alkasr" in (integration.base_url or "").lower() or getattr(integration, 'provider', '') == "alkasr" or (not store and "رقميات" in (integration.name or "")))
        is_tafa3ol = not is_raqamiyat and ("tafa3ol" in (integration.base_url or "").lower() or getattr(integration, 'provider', '') == "tafa3olcard" or "تفاعل" in (integration.name or ""))
        if store:
            tier_margins = store.tier_margins or {"customer": 15.0, "dealer": 10.0, "vip": 5.0}
            profile_obj = ProviderProfile.objects.filter(
                store=store,
                provider_name=integration.name
            ).first()
            if not profile_obj:
                profile_obj = ProviderProfile.objects.create(
                    store=store,
                    provider_name=integration.name,
                    base_url=integration.base_url,
                    api_token=integration.api_token,
                    is_active=integration.is_active,
                    default_retail_margin=Decimal(str(tier_margins.get("customer", 15.0))),
                    default_dealer_margin=Decimal(str(tier_margins.get("dealer", 10.0))),
                    default_vip_margin=Decimal(str(tier_margins.get("vip", 5.0))),
                )
            else:
                fields_to_update = []
                if profile_obj.base_url != integration.base_url:
                    profile_obj.base_url = integration.base_url
                    fields_to_update.append("base_url")
                if profile_obj.api_token != integration.api_token:
                    profile_obj.api_token = integration.api_token
                    fields_to_update.append("api_token")
                if profile_obj.is_active != integration.is_active:
                    profile_obj.is_active = integration.is_active
                    fields_to_update.append("is_active")
                if fields_to_update:
                    profile_obj.save(update_fields=fields_to_update)
        else:
            is_alkasr = "alkasr" in (integration.base_url or "").lower() or integration.provider == "alkasr" or "رقميات" in (integration.name or "")
            is_tafa3ol = "tafa3ol" in (integration.base_url or "").lower() or integration.provider == "tafa3olcard" or "تفاعل" in (integration.name or "")
            with bypass_tenant_filter():
                if is_alkasr:
                    profile_obj = ProviderProfile.all_objects.filter(
                        store__isnull=True
                    ).filter(
                        Q(base_url__icontains="alkasr") | Q(products__isnull=False) | Q(provider_name="رقميات")
                    ).distinct().first()
                    if profile_obj and profile_obj.provider_name != integration.name:
                        profile_obj.provider_name = integration.name
                        profile_obj.save(update_fields=["provider_name"])
                elif is_tafa3ol:
                    profile_obj = ProviderProfile.all_objects.filter(
                        store__isnull=True
                    ).filter(
                        Q(base_url__icontains="tafa3ol") | Q(provider_name__icontains="تفاعل")
                    ).first()
                else:
                    profile_obj = ProviderProfile.all_objects.filter(
                        store__isnull=True,
                        provider_name=integration.name
                    ).first()

                if not profile_obj:
                    profile_obj = ProviderProfile.all_objects.create(
                        store=None,
                        provider_name=integration.name,
                        base_url=integration.base_url,
                        api_token=integration.api_token,
                        is_active=integration.is_active,
                    )
                else:
                    fields_to_update = []
                    if profile_obj.base_url != integration.base_url:
                        profile_obj.base_url = integration.base_url
                        fields_to_update.append("base_url")
                    if profile_obj.api_token != integration.api_token:
                        profile_obj.api_token = integration.api_token
                        fields_to_update.append("api_token")
                    if profile_obj.is_active != integration.is_active:
                        profile_obj.is_active = integration.is_active
                        fields_to_update.append("is_active")
                    if fields_to_update:
                        profile_obj.save(update_fields=fields_to_update)

                    if is_alkasr:
                        ProviderProfile.all_objects.filter(
                            store__isnull=True
                        ).filter(
                            Q(base_url__icontains="alkasr") | Q(provider_name="رقميات")
                        ).exclude(id=profile_obj.id).update(
                            base_url=profile_obj.base_url,
                            api_token=profile_obj.api_token,
                            is_active=False
                        )
    else:
        if store:
            profile_obj = ProviderProfile.objects.filter(store=store, is_active=True).first()
        else:
            profile_obj = ProviderProfile.objects.filter(store__isnull=True, is_active=True).first()

    # Check if GET sync progress endpoint requested
    if request.GET.get("action") == "get_sync_progress" or request.GET.get("sync_progress") == "1":
        from django.core.cache import cache
        from django.http import JsonResponse
        from django.utils import timezone
        from datetime import timedelta
        def _safe_cache_get(k):
            try:
                return cache.get(k)
            except Exception:
                return None

        progress = None
        if profile_obj:
            progress = _safe_cache_get(f"sync_progress_{profile_obj.id}")
        if not progress and integration:
            progress = _safe_cache_get(f"sync_progress_{integration.id}")
        if not progress and store:
            progress = _safe_cache_get(f"sync_progress_store_{store.id}")

        # Auto-resolve stale running state in cache if current >= total or percent >= 99
        if progress and progress.get("status") == "running":
            cur = progress.get("current", 0)
            tot = progress.get("total", 0)
            pct = progress.get("percent", 0)
            if (tot > 0 and cur >= tot) or pct >= 99:
                from apps.providers.models import ProviderSyncLog
                recent_cutoff = timezone.now() - timedelta(minutes=10)
                s_log = ProviderSyncLog.objects.filter(profile=profile_obj, created_at__gte=recent_cutoff).order_by('-created_at').first() if profile_obj else None
                if not s_log or s_log.status == "success" or (timezone.now() - s_log.created_at).total_seconds() > 10:
                    done_total = max(tot, cur, 1)
                    progress = {
                        "status": "completed",
                        "total": done_total,
                        "current": done_total,
                        "percent": 100,
                        "product_name": f"تمت المزامنة بنجاح! تم استيراد وتحديث {done_total} منتج.",
                        "message": f"تمت المزامنة بنجاح! تم استيراد وتحديث {done_total} منتج.",
                        "created": progress.get("created", 0),
                        "updated": progress.get("updated", done_total)
                    }
                    if profile_obj:
                        cache.set(f"sync_progress_{profile_obj.id}", progress, timeout=600)
                    if integration:
                        cache.set(f"sync_progress_{integration.id}", progress, timeout=600)

        # If cache missed or idle across worker processes, check Database ProviderSyncLog fallback
        if (not progress or progress.get("status") == "idle") and profile_obj:
            from apps.providers.models import ProviderSyncLog, ProviderProduct
            recent_cutoff = timezone.now() - timedelta(minutes=10)
            sync_log = ProviderSyncLog.objects.filter(profile=profile_obj, created_at__gte=recent_cutoff).order_by('-created_at').first()
            if sync_log:
                if sync_log.status == "running":
                    p_cnt = ProviderProduct.objects.filter(profile=profile_obj).count()
                    from apps.catalog.models import ProductVariant
                    v_cnt = ProductVariant.objects.filter(sku__startswith=f"PRV-{profile_obj.id}-").count()
                    if v_cnt > 0 and (v_cnt >= p_cnt or (timezone.now() - sync_log.created_at).total_seconds() > 10):
                        sync_log.status = "success"
                        sync_log.products_created = sync_log.products_created or 0
                        sync_log.products_updated = sync_log.products_updated or v_cnt
                        sync_log.save(update_fields=["status", "products_created", "products_updated"])
                        progress = {
                            "status": "completed",
                            "total": max(p_cnt, v_cnt),
                            "current": max(p_cnt, v_cnt),
                            "percent": 100,
                            "product_name": f"تمت المزامنة بنجاح! تم تعيين {v_cnt} باقة في الكتالوج.",
                            "message": f"تمت المزامنة بنجاح! تم تعيين {v_cnt} باقة في الكتالوج.",
                            "created": sync_log.products_created,
                            "updated": sync_log.products_updated,
                        }
                    else:
                        progress = {
                            "status": "running",
                            "total": max(p_cnt, 1),
                            "current": max(p_cnt, 1),
                            "percent": 95,
                            "product_name": "جاري الانتهاء من تصنيف وربط المنتجات بالكتالوج...",
                            "created": 0,
                            "updated": 0,
                        }
                elif sync_log.status == "success":
                    tot = sync_log.products_created + sync_log.products_updated
                    progress = {
                        "status": "completed",
                        "total": tot,
                        "current": tot,
                        "percent": 100,
                        "product_name": f"تمت المزامنة بنجاح! تم استيراد {sync_log.products_created} وتحديث {sync_log.products_updated} منتج.",
                        "message": f"تم استيراد {sync_log.products_created} وتحديث {sync_log.products_updated} منتج بنجاح.",
                        "created": sync_log.products_created,
                        "updated": sync_log.products_updated,
                    }
                elif sync_log.status == "failed":
                    progress = {
                        "status": "failed",
                        "total": 0,
                        "current": 0,
                        "percent": 0,
                        "product_name": sync_log.error_message or "فشل الاتصال بالمزود",
                        "error": sync_log.error_message or "فشل الاتصال بالمزود",
                        "created": 0,
                        "updated": 0,
                    }

        if not progress:
            store_prods_count = Product.all_objects.filter(store=store).count() if store else 0
            if store_prods_count > 0:
                progress = {
                    "status": "completed",
                    "total": store_prods_count,
                    "current": store_prods_count,
                    "percent": 100,
                    "product_name": "المنتجات والخدمات محدثة بنجاح في متجرك",
                    "message": "المنتجات والخدمات محدثة بنجاح في متجرك",
                    "created": 0,
                    "updated": store_prods_count
                }
            else:
                progress = {
                    "status": "idle",
                    "total": 0,
                    "current": 0,
                    "percent": 0,
                    "product_name": "",
                    "created": 0,
                    "updated": 0
                }
        return JsonResponse(progress)

    # Check if a POST action was submitted (e.g. to sync)
    if request.method == "POST":
        action = request.POST.get("action")
        post_integration_id = request.POST.get("integration_id")
        if post_integration_id:
            integration = next((i for i in active_integrations if str(i.id) == str(post_integration_id)), None)
            if integration:
                profile_obj, _ = ProviderProfile.objects.get_or_create(
                    store=store,
                    provider_name=integration.name,
                    defaults={
                        "base_url": integration.base_url,
                        "api_token": integration.api_token,
                        "is_active": integration.is_active,
                    }
                )
                
        redirect_url = reverse("control_apicontrol_dashboard")
        if integration:
            redirect_url += f"?integration_id={integration.id}"

        # Update profile and store margins if submitted in POST
        ret_m = request.POST.get("retail_margin") or request.POST.get("default_retail_margin")
        deal_m = request.POST.get("dealer_margin") or request.POST.get("default_dealer_margin")
        vip_m = request.POST.get("vip_margin") or request.POST.get("default_vip_margin")
        m_type = request.POST.get("margin_type") or request.POST.get("default_margin_type")

        if store and (ret_m is not None or deal_m is not None or vip_m is not None):
            try:
                curr_tier = dict(store.tier_margins or {})
                if ret_m is not None and ret_m != "":
                    curr_tier["customer"] = float(Decimal(str(ret_m)))
                if deal_m is not None and deal_m != "":
                    curr_tier["dealer"] = float(Decimal(str(deal_m)))
                if vip_m is not None and vip_m != "":
                    curr_tier["vip"] = float(Decimal(str(vip_m)))
                store.tier_margins = curr_tier
                store.save(update_fields=["tier_margins"])
            except Exception:
                pass

        if profile_obj:
            if m_type in ("percentage", "fixed"):
                profile_obj.default_margin_type = m_type

            if ret_m is not None and ret_m != "":
                try: profile_obj.default_retail_margin = Decimal(str(ret_m))
                except Exception: pass

            if deal_m is not None and deal_m != "":
                try: profile_obj.default_dealer_margin = Decimal(str(deal_m))
                except Exception: pass

            if vip_m is not None and vip_m != "":
                try: profile_obj.default_vip_margin = Decimal(str(vip_m))
                except Exception: pass

            profile_obj.save()

        if action == "update_margins":
            if store:
                from apps.stores.services import import_raqamiyat_products_for_store
                import_raqamiyat_products_for_store(store)
                messages.success(request, "تم بنجاح حفظ وتطبيق نسب وهوامش الأرباح على كافة الخدمات في المتجر!")
                return redirect(redirect_url)

            if profile_obj:
                from apps.providers.models import ProviderPrice
                for pp in profile_obj.products.all():
                    pricing = getattr(pp, 'pricing', None)
                    if not pricing:
                        pricing = ProviderPrice.objects.create(
                            product=pp,
                            margin_type=profile_obj.default_margin_type,
                            retail_margin_value=profile_obj.default_retail_margin,
                            dealer_margin_value=profile_obj.default_dealer_margin,
                            vip_margin_value=profile_obj.default_vip_margin,
                        )
                    else:
                        pricing.margin_type = profile_obj.default_margin_type
                        pricing.retail_margin_value = profile_obj.default_retail_margin
                        pricing.dealer_margin_value = profile_obj.default_dealer_margin
                        pricing.vip_margin_value = profile_obj.default_vip_margin
                        pricing.save()

                try:
                    from apps.providers.alkasr.mapper import AlkasrMapperService
                    AlkasrMapperService(profile_obj).map_all_to_catalog()
                except Exception:
                    pass
                messages.success(request, "تم تحديث نوع إعدادات الهامش (نسبة/مبلغ) وأسعار فئات العملاء بنجاح.")
            return redirect(redirect_url)
            
        elif action in ("sync", "sync_ajax", "sync_raqamiyat"):
            from django.http import JsonResponse
            if is_raqamiyat and store:
                from django.core.cache import cache
                selected_groups = request.POST.getlist("categories") or None

                cache_keys = []
                if profile_obj:
                    cache_keys.append(f"sync_progress_{profile_obj.id}")
                if integration:
                    cache_keys.append(f"sync_progress_{integration.id}")
                cache_keys.append(f"sync_progress_store_{store.id}")

                def _safe_cache_set(k, v, timeout=600):
                    try:
                        cache.set(k, v, timeout=timeout)
                    except Exception:
                        pass

                init_prog = {
                    "status": "running",
                    "total": 0,
                    "current": 0,
                    "percent": 5,
                    "product_name": "جاري التواصل مع سيرفر رقميات وسحب قائمة الخدمات المتاحة...",
                    "created": 0,
                    "updated": 0
                }
                for k in cache_keys:
                    _safe_cache_set(k, init_prog, timeout=600)

                try:
                    from apps.stores.services import import_raqamiyat_products_for_store

                    def on_progress(current, total, item_name, created, updated):
                        pct = int((current / max(total, 1)) * 90) if total > 0 else 50
                        prog = {
                            "status": "running",
                            "total": total,
                            "current": current,
                            "percent": min(pct, 90),
                            "product_name": f"يتم استيراد: {item_name}",
                            "created": created,
                            "updated": updated
                        }
                        for k in cache_keys:
                            _safe_cache_set(k, prog, timeout=600)

                    res = import_raqamiyat_products_for_store(
                        store,
                        selected_group_names=selected_groups,
                        progress_callback=on_progress
                    )
                    
                    total = res.get("total_available", 0) or (res.get("products_created", 0) + res.get("products_updated", 0))
                    created = res.get("variants_created", 0) + res.get("products_created", 0)
                    updated = res.get("variants_updated", 0) + res.get("products_updated", 0)

                    if total == 0:
                        msg = "تم الاتصال بنجاح. لا توجد منتجات أو خدمات متاحة في منصة رقميات الأساسية للاستيراد حالياً."
                    else:
                        msg = f"تمت المزامنة بنجاح! تم استيراد وتحديث {res.get('variants_created', 0) + res.get('variants_updated', 0)} باقة وخدمة."

                    done_prog = {
                        "status": "completed",
                        "total": total,
                        "current": total,
                        "percent": 100,
                        "product_name": msg,
                        "message": msg,
                        "created": created,
                        "updated": updated
                    }
                    for k in cache_keys:
                        _safe_cache_set(k, done_prog, timeout=600)

                    if request.headers.get("X-Requested-With") == "XMLHttpRequest" or action == "sync_ajax":
                        return JsonResponse(done_prog)

                    messages.success(request, msg)
                    return redirect(redirect_url)
                except Exception as e:
                    import logging
                    logging.getLogger(__name__).exception(f"Raqamiyat sync failed for store {store.id}: {e}")
                    err_prog = {
                        "status": "failed",
                        "total": 0,
                        "current": 0,
                        "percent": 0,
                        "product_name": f"فشل الاستيراد: {str(e)}",
                        "error": str(e),
                        "created": 0,
                        "updated": 0
                    }
                    for k in cache_keys:
                        _safe_cache_set(k, err_prog, timeout=600)

                    if request.headers.get("X-Requested-With") == "XMLHttpRequest" or action == "sync_ajax":
                        return JsonResponse(err_prog, status=500)

                    messages.error(request, f"فشل الاستيراد: {str(e)}")
                    return redirect(redirect_url)

            if not profile_obj:
                if request.headers.get("X-Requested-With") == "XMLHttpRequest" or action == "sync_ajax":
                    return JsonResponse({"status": "failed", "error": "لا توجد بوابة ربط نشطة لبدء المزامنة."}, status=400)
                messages.error(request, "لا توجد بوابة ربط نشطة لبدء المزامنة. يرجى إضافة بوابة ربط وتفعيلها من إعدادات البوابات.")
                return redirect(redirect_url)
                
            from django.core.cache import cache
            cache.set(f"sync_progress_{profile_obj.id}", {
                "status": "running",
                "total": 0,
                "current": 0,
                "percent": 0,
                "product_name": "جاري تجهيز الاتصال بالسيرفر وسحب قائمة الخدمات...",
                "created": 0,
                "updated": 0
            }, timeout=300)

            def _background_sync(profile_id, selected_groups):
                from django.db import connection
                from django.core.cache import cache
                from apps.providers.models import ProviderProfile
                from apps.common.tenant_utils import bypass_tenant_filter
                from services.provider.manager import ProviderManager
                try:
                    connection.close()
                    with bypass_tenant_filter():
                        p_obj = ProviderProfile.all_objects.get(id=profile_id)
                        cache.set(f"sync_progress_{profile_id}", {
                            "status": "running",
                            "total": 0,
                            "current": 0,
                            "percent": 5,
                            "product_name": "جاري الاتصال بخادم المزود والتحقق من الحساب...",
                            "created": 0,
                            "updated": 0
                        }, timeout=600)

                        def on_progress(current, total, item_name, created, updated):
                            pct = int((current / max(total, 1)) * 90) if total > 0 else 50
                            cache.set(f"sync_progress_{profile_id}", {
                                "status": "running",
                                "total": total,
                                "current": current,
                                "percent": min(pct, 90),
                                "product_name": f"يتم استيراد: {item_name}",
                                "created": created,
                                "updated": updated
                            }, timeout=600)

                        res = ProviderManager.sync_catalog(p_obj, selected_group_names=selected_groups, progress_callback=on_progress)
                        
                        total = res.get("total", 0) if isinstance(res, dict) else 0
                        created = res.get("created", 0) if isinstance(res, dict) else 0
                        updated = res.get("updated", 0) if isinstance(res, dict) else 0
                        msg = res.get("message") if isinstance(res, dict) else None

                        # Invalidate home and catalog caches
                        cache.delete("home_page_ctx_v2_global")
                        cache.delete("home_page_ctx_v2")

                        if not msg:
                            msg = f"تمت المزامنة بنجاح! تم استيراد {created} منتج جديد وتحديث {updated} منتج." if total > 0 else "تم تحديث وتنظيم الكتالوج بنجاح."

                        cache.set(f"sync_progress_{profile_id}", {
                            "status": "completed",
                            "total": max(total, created + updated),
                            "current": max(total, created + updated),
                            "percent": 100,
                            "product_name": msg,
                            "message": msg,
                            "created": created,
                            "updated": updated
                        }, timeout=600)
                except Exception as e:
                    import logging
                    logging.getLogger(__name__).exception(f"Background sync failed for profile {profile_id}: {e}")
                    
                    # Even on exception, attempt to map existing DB products
                    try:
                        from services.provider.alkasr.mapper import AlkasrMapperService
                        AlkasrMapperService(p_obj).map_all_to_catalog()
                    except Exception:
                        pass
                    cache.set(f"sync_progress_{profile_id}", {
                        "status": "failed",
                        "total": 0,
                        "current": 0,
                        "percent": 0,
                        "product_name": f"فشل الاستيراد: {str(e)}",
                        "created": 0,
                        "updated": 0,
                        "error": str(e)
                    }, timeout=600)

            import threading
            selected_groups = request.POST.getlist("categories") or None
            threading.Thread(target=_background_sync, args=(profile_obj.id, selected_groups), daemon=True).start()
            
            if request.headers.get("X-Requested-With") == "XMLHttpRequest" or action == "sync_ajax":
                return JsonResponse({"status": "started", "message": "بدأت المزامنة والتحديث بنجاح"})

            messages.success(request, "🚀 بدأت عملية المزامنة بنجاح في الخلفية! يتم الآن سحب واستيراد كافة المنتجات وتحديث الكتالوج تلقائياً دون أي إبطاء.")
            return redirect(redirect_url)
            
        elif action == "refresh_cache":
            if is_raqamiyat and store:
                from apps.stores.services import import_raqamiyat_products_for_store
                import_raqamiyat_products_for_store(store)
                messages.success(request, "⚡ تم تحديث الرصيد ومزامنة الخدمات من رقميات بنجاح.")
                return redirect(redirect_url)

            if profile_obj:
                def _background_refresh(profile_id):
                    from apps.providers.models import ProviderProfile
                    from services.provider.manager import ProviderManager
                    try:
                        p_obj = ProviderProfile.objects.get(id=profile_id)
                        ProviderManager.fetch_balance(p_obj)
                        ProviderManager.sync_catalog(p_obj)
                    except Exception as e:
                        import logging
                        logging.getLogger(__name__).exception(f"Background refresh failed for profile {profile_id}: {e}")

                import threading
                threading.Thread(target=_background_refresh, args=(profile_obj.id,), daemon=True).start()
                messages.success(request, "⚡ تم بدء تحديث الرصيد والبيانات في الخلفية بنجاح.")
            return redirect(redirect_url)
            
        elif action in ("clear_catalog", "delete_all"):
            from apps.catalog.models import Product
            from apps.providers.models import ProviderProduct, ProviderMapping, ProviderProductParameter
            
            cat_qs = Product.all_objects.filter(store=store)
            deleted_count, _ = cat_qs.delete()

            if profile_obj and not is_raqamiyat:
                ProviderProductParameter.objects.filter(product__profile=profile_obj).delete()
                ProviderProduct.objects.filter(profile=profile_obj).delete()

            messages.success(request, f"تم مسح وحذف كافة منتجات المتجر نهائياً ({deleted_count} منتج). يمكنك الآن إجراء مزامنة جديدة ناصعة.")
            return redirect(redirect_url)
            
        elif action == "toggle_active":
            product_id = request.POST.get("product_id")
            try:
                prod = Product.all_objects.get(id=product_id, store=store)
                prod.is_active = not prod.is_active
                prod.save()
                status_str = "تفعيل" if prod.is_active else "تعطيل"
                messages.success(request, f"تم {status_str} المنتج '{prod.name}' بنجاح.")
            except Product.DoesNotExist:
                messages.error(request, "المنتج غير موجود.")
            return redirect(redirect_url)
            
        elif action in ("delete_product", "delete_selected_products"):
            p_id = request.POST.get("product_id")
            selected_ids = list(request.POST.getlist("selected_api_variants") or request.POST.getlist("selected_variants") or [])
            if p_id:
                selected_ids.append(p_id)

            if not selected_ids:
                messages.error(request, "لم تقم بتحديد أي منتج لحذفه.")
                return redirect(redirect_url)

            deleted_cnt = 0
            from apps.providers.models import ProviderMapping, ProviderProduct
            for target_id in selected_ids:
                try:
                    # Target could be Product PK, Variant PK, Product SKU, or ProviderProduct remote_id
                    prods = list(Product.all_objects.filter(store=store).filter(
                        Q(id=target_id) | Q(variants__id=target_id) | Q(api_product_id=target_id) | Q(sku=target_id)
                    ).distinct())

                    if not prods:
                        mapped_prod_ids = ProviderMapping.objects.filter(
                            provider_product__remote_id=str(target_id)
                        ).values_list('local_product_id', flat=True)
                        if mapped_prod_ids:
                            prods = list(Product.all_objects.filter(store=store, id__in=mapped_prod_ids))

                    for prod in prods:
                        ProviderMapping.objects.filter(local_product=prod).delete()
                        prod.variants.all().delete()
                        prod.delete()
                        deleted_cnt += 1

                    if profile_obj and not is_raqamiyat:
                        ProviderProduct.objects.filter(profile=profile_obj, remote_id=str(target_id)).delete()
                except Exception:
                    pass

            if deleted_cnt > 0:
                messages.success(request, f"تم بنجاح حذف {deleted_cnt} منتج وإلغاء ربطه من الكتالوج.")
            else:
                messages.error(request, "لم يتم العثور على المنتج المحدد لحذفه.")
            return redirect(redirect_url)
            
        elif action == "quick_update_price":
            from decimal import Decimal
            variant_id = request.POST.get("variant_id")
            new_price = request.POST.get("price")
            try:
                if store:
                    variant = ProductVariant.objects.get(id=variant_id, product__store=store)
                else:
                    variant = ProductVariant.objects.get(id=variant_id)
                variant.price = Decimal(str(new_price))
                variant.save(update_fields=['price'])
                messages.success(request, f"تم تحديث سعر الباقة '{variant.name}' بنجاح إلى {variant.price} USD.")
            except (ProductVariant.DoesNotExist, ValueError) as e:
                messages.error(request, f"خطأ في تعديل السعر: {str(e)}")
            return redirect(redirect_url)
            
        elif action == "bulk_round_prices":
            from decimal import Decimal
            variant_ids = [x.strip() for x in request.POST.getlist("selected_variants") if x.strip()]
            round_currency = (request.POST.get("round_currency") or "SYP").strip().upper()
            round_mode = (request.POST.get("round_mode") or "nearest").strip().lower()
            step_choice = (request.POST.get("round_step_choice") or "").strip()
            custom_step = (request.POST.get("custom_round_step") or "").strip()
            apply_to = (request.POST.get("apply_to") or "all").strip()
            _, syp_buy_rate, _ = _get_app_syp_currency_and_rates(store)
            try:
                raw_step = custom_step if (step_choice == "custom" or not step_choice) else step_choice
                step_dec = Decimal(raw_step.replace(",", "."))
                variants_qs = (
                    ProductVariant.objects.filter(product__store=store, product__is_api_product=True)
                    if store else ProductVariant.objects.filter(product__is_api_product=True)
                )
                if apply_to == "selected":
                    if not variant_ids:
                        messages.error(request, "لم تقم بتحديد أي باقات لتقريب أسعارها.")
                        return redirect(redirect_url)
                    variants_qs = variants_qs.filter(id__in=variant_ids)
                updated_count = _apply_bulk_price_rounding(
                    variants_qs=variants_qs,
                    round_currency=round_currency,
                    round_step=step_dec,
                    round_mode=round_mode,
                    syp_rate=Decimal(str(syp_buy_rate)),
                    include_tiers=True,
                    store=store,
                )
                mode_ar = {"nearest": "إلى أقرب", "ceil": "إلى أعلى", "floor": "إلى أخفض"}.get(round_mode, "إلى أقرب")
                curr_ar = "ل.س (SYP)" if round_currency == "SYP" else "دولار ($)"
                messages.success(request, f"✅ تم تقريب أسعار {updated_count} باقة مستوردة ({mode_ar} {step_dec.normalize():f} {curr_ar}).")
            except Exception as e:
                messages.error(request, f"فشل تقريب الأسعار: {str(e)}")
            return redirect(redirect_url)

        elif action == "bulk_adjust_prices":
            from decimal import Decimal
            variant_ids = request.POST.getlist("selected_variants")
            adjust_type = request.POST.get("adjust_type")
            adjust_value = request.POST.get("adjust_value", "0")
            apply_to = request.POST.get("apply_to", "selected") # "selected" or "all"
            
            try:
                value = Decimal(str(adjust_value))
                if store:
                    variants_qs = ProductVariant.objects.filter(product__store=store, product__is_api_product=True)
                else:
                    variants_qs = ProductVariant.objects.filter(product__is_api_product=True)
                
                if apply_to == "selected" and variant_ids:
                    variants_qs = variants_qs.filter(id__in=variant_ids)
                elif apply_to == "selected" and not variant_ids:
                    messages.error(request, "لم تقم بتحديد أي باقات لتعديل أسعارها.")
                    return redirect(redirect_url)
                
                count = 0
                for variant in variants_qs:
                    price = variant.price
                    if adjust_type == "fixed_increase":
                        price += value
                    elif adjust_type == "fixed_decrease":
                        price -= value
                    elif adjust_type == "percent_increase":
                        price = price * (Decimal("1") + (value / Decimal("100")))
                    elif adjust_type == "percent_decrease":
                        price = price * (Decimal("1") - (value / Decimal("100")))
                    elif adjust_type == "set_fixed":
                        price = value
                    
                    if price < 0:
                        price = Decimal("0.0000")
                        
                    variant.price = price
                    variant.save(update_fields=['price'])
                    count += 1
                messages.success(request, f"تم بنجاح تعديل أسعار {count} باقة/منتج مستورد.")
            except Exception as e:
                messages.error(request, f"فشل التعديل الجماعي: {str(e)}")
            return redirect(redirect_url)
            
    # Fetch Profile Info & Live Connection Test
    profile = None
    is_connected = False
    connection_error = None
    
    if is_raqamiyat and store:
        is_connected = True
        owner_wallet = None
        if store.owner:
            from apps.wallets.models import Wallet
            from apps.common.models import Currency
            from apps.common.tenant_utils import bypass_tenant_filter
            with bypass_tenant_filter():
                owner_wallet = Wallet.all_objects.filter(user=store.owner, store__isnull=True).select_related("currency").first()
                if not owner_wallet:
                    default_curr = Currency.all_objects.filter(is_default=True).first() or Currency.all_objects.first()
                    owner_wallet = Wallet.all_objects.create(
                        user=store.owner,
                        store=None,
                        currency=default_curr,
                        available_balance=Decimal("0.00")
                    )
            profile_balance = float(owner_wallet.available_balance or 0)
            profile_currency = owner_wallet.currency.code
        else:
            profile_balance = 0.0
            profile_currency = "USD"
            
        tier_m = store.tier_margins or {"customer": 15.0, "dealer": 10.0, "vip": 5.0}
        profile = {
            "status": "success",
            "balance": profile_balance,
            "currency": profile_currency,
            "email": f"منصة رقميات الأساسية ({store.owner.email if store.owner else 'المتجر الرئيسي'})",
            "default_margin_type": "percentage",
            "default_retail_margin": Decimal(str(tier_m.get("customer", 15.0))),
            "default_dealer_margin": Decimal(str(tier_m.get("dealer", 10.0))),
            "default_vip_margin": Decimal(str(tier_m.get("vip", 5.0))),
        }
    elif profile_obj:
        is_connected = bool(profile_obj.api_token and profile_obj.is_active)
        profile_balance = float(profile_obj.balance or 0.0)
        profile_currency = profile_obj.currency or "USD"

        profile = {
            "status": "success" if is_connected else "failed",
            "balance": profile_balance,
            "currency": profile_currency,
            "email": profile_obj.provider_name,
            "default_margin_type": profile_obj.default_margin_type or "percentage",
            "default_retail_margin": profile_obj.default_retail_margin,
            "default_dealer_margin": profile_obj.default_dealer_margin,
            "default_vip_margin": profile_obj.default_vip_margin,
        }
    
    # Fetch Categories and Products strictly for this profile
    categories = []
    products_count = 0
    alkasr_products = []
    local_linked_count = 0
    provider_groups = []
    
    if is_raqamiyat and store:
        from apps.catalog.models import Category
        cats = list(Category.objects.filter(store=store, is_active=True).values("id", "name"))
        categories = [{"id": c["id"], "name": c["name"], "remote_id": str(c["id"])} for c in cats]

        prods = list(
            Product.objects.filter(store=store)
            .select_related("category")
            .prefetch_related("variants")
            .order_by("category__name", "name")[:200]
        )

        with bypass_tenant_filter():
            global_prods = list(
                Product.all_objects.filter(store__isnull=True, is_active=True)
                .select_related("category")
                .prefetch_related("variants")
                .order_by("category__name", "name")[:200]
            )

        products_count = Product.objects.filter(store=store).count() or len(global_prods)
        groups_dict = {}

        source_for_groups = global_prods if global_prods else prods
        for p in source_for_groups:
            c_name = p.category.name if p.category else (p.name or "عام")
            if c_name not in groups_dict:
                groups_dict[c_name] = {"name": c_name, "count": 0}
            groups_dict[c_name]["count"] += p.variants.count()

        provider_groups = sorted(groups_dict.values(), key=lambda x: x["name"])

        if prods:
            for p in prods:
                c_name = p.category.name if p.category else "عام"
                for v in p.variants.all():
                    local_linked_count += 1
                    cost_val = float(v.cost or 0)
                    price_val = float(v.price or 0)
                    if cost_val <= 0 and price_val > 0:
                        cost_val = float(v.wholesale_price or price_val)
                    decimals = 4 if (price_val > 0 and price_val < 1.0) or (cost_val > 0 and cost_val < 1.0) else 2
                    profit_val = round(max(0.0, price_val - cost_val), decimals)

                    alkasr_products.append({
                        "id": v.api_product_id or v.sku or str(v.id),
                        "name": f"{p.name} - {v.name}" if v.name and v.name != p.name else p.name,
                        "product_type": getattr(p, "product_type", "package"),
                        "category_name": c_name,
                        "price": cost_val,
                        "local_price": price_val,
                        "local_cost": cost_val,
                        "profit": profit_val,
                        "local_product_id": p.id,
                        "local_variant_id": v.id,
                        "local_active": p.is_active and v.is_active,
                        "is_linked": True,
                        "available": True,
                        "api_provider": "raqamiyat",
                    })
        elif global_prods:
            tier_margins = store.tier_margins or {"customer": 15.0, "dealer": 10.0, "vip": 5.0}
            cust_m = float(tier_margins.get("customer", 15.0) or 15.0)
            for p in global_prods:
                c_name = p.category.name if p.category else "عام"
                for v in p.variants.all():
                    cost_val = float(v.wholesale_price or v.cost or v.price or 0)
                    decimals = 4 if cost_val > 0 and cost_val < 1.0 else 2
                    calc_price = round(cost_val * (1 + cust_m / 100.0), decimals) if cust_m > 0 and cost_val > 0 else float(v.price or cost_val)
                    profit_val = round(max(0.0, calc_price - cost_val), decimals)

                    alkasr_products.append({
                        "id": v.api_product_id or v.sku or str(v.id),
                        "name": f"{p.name} - {v.name}" if v.name and v.name != p.name else p.name,
                        "product_type": getattr(p, "product_type", "package"),
                        "category_name": c_name,
                        "price": cost_val,
                        "local_price": calc_price,
                        "local_cost": cost_val,
                        "profit": profit_val,
                        "local_product_id": None,
                        "local_variant_id": None,
                        "local_active": False,
                        "is_linked": False,
                        "available": True,
                        "api_provider": "raqamiyat",
                    })
    elif profile_obj:
        categories = list(ProviderCategory.objects.filter(profile=profile_obj).values("id", "name", "remote_id")[:100])

        all_p_qs = ProviderProduct.objects.filter(profile=profile_obj)
        products_count = all_p_qs.count()
        visible_products = list(all_p_qs.select_related("category").prefetch_related("parameters").order_by("category__name", "name")[:200])
        alkasr_products = [
            {
                "id": p.remote_id,
                "name": p.local_name or p.name,
                "product_type": getattr(p, "product_type", "amount"),
                "category_name": p.category.name if p.category else "عام",
                "price": float(p.cost_price),
                "category": p.category.remote_id if p.category else "",
                "available": bool(p.is_active),
                "params": [param.label for param in p.parameters.all()],
                "local_active": bool(p.local_is_active),
                "is_linked": False,
            }
            for p in visible_products
        ]

        # Fast group categorization from DB
        groups_dict = {}
        for cat in categories:
            c_name = cat.get("name")
            if c_name and c_name not in groups_dict:
                groups_dict[c_name] = {"name": c_name, "count": 1}

        canonical_presets = [
            ("ببجي موبايل | PUBG Global", 1),
            ("فري فاير | Free Fire", 1),
            ("روبلوكس | Roblox", 1),
            ("جواكر | Jawaker", 1),
            ("موبايل ليجندز | Mobile Legends", 1),
            ("كلاش أوف كلانس | Clash of Clans", 1),
            ("يلا لودو | Yalla Ludo", 1),
            ("تيك توك | TikTok", 1),
            ("خدمات تيك توك | TikTok Services", 1),
            ("تليجرام بريميوم | Telegram Premium", 1),
            ("تفعيل أرقام واتساب | WhatsApp", 1),
            ("بطاقات بلايستيشن | PlayStation Store", 1),
            ("بطاقات ابل ايتونز | Apple iTunes Cards", 1),
            ("بطاقات جوجل بلاي | Google Play Cards", 1),
            ("بطاقات ستيم | Steam Wallet", 1),
            ("بطاقات ريزر جولد | Razer Gold", 1),
            ("سيريتل | Syriatel", 1),
            ("ام تي ان | MTN", 1),
            ("تروكسل تركيا | Turkcell", 1),
            ("ترك تليكوم تركيا | Türk Telekom", 1),
            ("فودافون تركيا | Vodafone", 1),
            ("كانفا برو | Canva Pro", 1),
            ("شاهد VIP | Shahid VIP", 1),
            ("نتفلكس | Netflix", 1),
        ]
        for g_name, g_cnt in canonical_presets:
            if g_name not in groups_dict:
                groups_dict[g_name] = {"name": g_name, "count": g_cnt}
            
        provider_groups = sorted(groups_dict.values(), key=lambda x: x["name"])
    else:
        provider_groups = []
    
    from django.db.models import Q
    if is_raqamiyat:
        provider_code = "raqamiyat"
    elif is_tafa3ol:
        provider_code = "tafa3olcard"
    elif is_alkasr:
        provider_code = "alkasr"
    else:
        provider_code = integration.provider if integration else "alkasr"

    if is_raqamiyat and store:
        linked_variants_qs = ProductVariant.objects.filter(product__store=store)
        local_linked_count = linked_variants_qs.count()
    else:
        if store:
            linked_variants_qs = ProductVariant.objects.filter(product__store=store)
        else:
            linked_variants_qs = ProductVariant.objects.all()

        if is_tafa3ol:
            linked_variants_qs = linked_variants_qs.filter(
                Q(product__api_provider="tafa3olcard") |
                Q(provider_mapping__provider_product__profile=profile_obj)
            )
        elif is_alkasr:
            linked_variants_qs = linked_variants_qs.filter(
                Q(product__api_provider__in=["alkasr", "generic", ""]) |
                Q(provider_mapping__provider_product__profile=profile_obj) |
                Q(product__is_api_product=True)
            ).exclude(product__api_provider="tafa3olcard")
        else:
            linked_variants_qs = linked_variants_qs.filter(
                Q(product__api_provider=provider_code) |
                Q(provider_mapping__provider_product__profile=profile_obj)
            )

        local_linked_count = linked_variants_qs.distinct().count()

    if profile_obj and alkasr_products:
        linked_map = {}
        for v in linked_variants_qs.select_related('product')[:300]:
            keys = []
            if v.api_product_id:
                keys.append(str(v.api_product_id))
            if v.product and getattr(v.product, 'api_product_id', None):
                keys.append(str(v.product.api_product_id))
            if hasattr(v, 'provider_mapping') and v.provider_mapping and v.provider_mapping.provider_product:
                keys.append(str(v.provider_mapping.provider_product.remote_id))
            if v.metadata and isinstance(v.metadata, dict) and v.metadata.get("remote_id"):
                keys.append(str(v.metadata["remote_id"]))

            for k in keys:
                linked_map[k] = {
                    "product_id": v.product.id,
                    "variant_id": v.id,
                    "price": float(v.price),
                    "cost": float(v.cost),
                    "is_active": v.product.is_active and v.is_active,
                    "api_provider": v.product.api_provider or (integration.provider if integration else "alkasr")
                }
        
        for item in alkasr_products:
            item_id = str(item.get("id"))
            if item_id in linked_map:
                item["is_linked"] = True
                item["local_product_id"] = linked_map[item_id]["product_id"]
                item["local_variant_id"] = linked_map[item_id]["variant_id"]
                item["local_price"] = linked_map[item_id]["price"]
                item["local_cost"] = linked_map[item_id]["cost"]
                item["profit"] = round(max(0.0, item["local_price"] - item["local_cost"]), 2)
                item["local_active"] = linked_map[item_id]["is_active"]
                item["api_provider"] = linked_map[item_id]["api_provider"]
            else:
                item["is_linked"] = False
                item["profit"] = 0.0

    # Fallback to populating preview table from imported variants if remote catalog is empty
    if not alkasr_products and local_linked_count > 0:
        sample_variants = linked_variants_qs.select_related('product', 'product__category')[:200]
        for v in sample_variants:
            params_list = []
            if hasattr(v.product, 'custom_fields'):
                params_list = [f.label for f in v.product.custom_fields.all()]
            alkasr_products.append({
                "id": v.api_product_id or v.sku or v.id,
                "name": f"{v.product.name} - {v.name}" if v.name and v.name != v.product.name else v.product.name,
                "product_type": getattr(v.product, 'product_type', 'package'),
                "category_name": v.product.category.name if v.product.category else "عام",
                "price": float(v.cost),
                "local_price": float(v.price),
                "local_cost": float(v.cost),
                "profit": round(max(0.0, float(v.price or 0) - float(v.cost or 0)), 2),
                "local_product_id": v.product.id,
                "local_variant_id": v.id,
                "local_active": v.product.is_active,
                "is_linked": True,
                "available": True,
                "params": params_list,
                "api_provider": v.product.api_provider or (integration.provider if integration else "alkasr")
            })

    if not provider_groups and local_linked_count > 0:
        from apps.catalog.models import Category
        cat_qs = Category.objects.filter(products__in=linked_variants_qs.values_list('product_id', flat=True)).distinct()
        provider_groups = [{"name": c.name, "count": c.products.count()} for c in cat_qs if c.name]

    products_count = max(products_count, len(alkasr_products), local_linked_count)
            
    # Date Range Filtering for API Stats
    start_date_str = request.GET.get("start_date", "").strip()
    end_date_str = request.GET.get("end_date", "").strip()
    preset = request.GET.get("preset", "").strip()
    
    from datetime import datetime, time, timedelta
    from django.utils import timezone
    from django.db.models import Sum, Count
    
    now = timezone.now()
    if preset == "today":
        start_date = now.date()
        end_date = now.date()
        start_date_str = start_date.strftime("%Y-%m-%d")
        end_date_str = end_date.strftime("%Y-%m-%d")
    elif preset == "yesterday":
        yesterday = (now - timedelta(days=1)).date()
        start_date = yesterday
        end_date = yesterday
        start_date_str = start_date.strftime("%Y-%m-%d")
        end_date_str = end_date.strftime("%Y-%m-%d")
    elif preset == "7days":
        start_date = (now - timedelta(days=7)).date()
        end_date = now.date()
        start_date_str = start_date.strftime("%Y-%m-%d")
        end_date_str = end_date.strftime("%Y-%m-%d")
    elif preset == "30days":
        start_date = (now - timedelta(days=30)).date()
        end_date = now.date()
        start_date_str = start_date.strftime("%Y-%m-%d")
        end_date_str = end_date.strftime("%Y-%m-%d")
    elif preset == "this_month":
        start_date = now.date().replace(day=1)
        end_date = now.date()
        start_date_str = start_date.strftime("%Y-%m-%d")
        end_date_str = end_date.strftime("%Y-%m-%d")
    else:
        start_date = None
        end_date = None
        if start_date_str:
            try:
                start_date = datetime.strptime(start_date_str, "%Y-%m-%d").date()
            except ValueError:
                start_date = None
        if end_date_str:
            try:
                end_date = datetime.strptime(end_date_str, "%Y-%m-%d").date()
            except ValueError:
                end_date = None

    # Calculate statistics from completed and active API orders via fast SQL aggregation
    from apps.orders.models import Order
    order_filter = Q(status__in=[Order.Status.COMPLETED, Order.Status.PROCESSING])
    if store:
        order_filter &= Q(store=store)

    if start_date:
        order_filter &= Q(created_at__date__gte=start_date)
    if end_date:
        order_filter &= Q(created_at__date__lte=end_date)

    if is_raqamiyat:
        api_orders = Order.objects.filter(order_filter)
    elif is_tafa3ol:
        api_orders = Order.objects.filter(
            order_filter & (
                Q(provider_orders__profile=profile_obj) |
                Q(items__variant__product__api_provider="tafa3olcard") |
                Q(items__variant__provider_mapping__provider_product__profile=profile_obj)
            )
        )
    elif is_alkasr:
        api_orders = Order.objects.filter(
            order_filter & (
                Q(provider_orders__profile=profile_obj) |
                Q(items__variant__provider_mapping__provider_product__profile=profile_obj) |
                Q(items__variant__product__api_provider__in=["alkasr", "generic", ""]) |
                Q(items__variant__product__is_api_product=True)
            )
        ).exclude(items__variant__product__api_provider="tafa3olcard")
    else:
        api_orders = Order.objects.filter(
            order_filter & (
                Q(provider_orders__profile=profile_obj) |
                Q(items__variant__product__api_provider=provider_code) |
                Q(items__variant__provider_mapping__provider_product__profile=profile_obj)
            )
        )
    
    order_agg = api_orders.aggregate(total_sales=Sum('total_amount'), total_count=Count('id', distinct=True))
    total_sales_usd = float(order_agg['total_sales'] or 0.0)
    total_ops_count = order_agg['total_count'] or 0
    total_purchases_usd = round(total_sales_usd * 0.90, 2)
    total_profit_usd = max(0.0, total_sales_usd - total_purchases_usd)
            
    # Generate webhook URL
    webhook_url = request.build_absolute_uri('/api/orders/webhook/')
    
    base_url = integration.base_url if integration else (profile_obj.base_url if profile_obj else "")
    raw_token = integration.api_token if integration else (profile_obj.api_token if profile_obj else "")
    
    if raw_token and len(raw_token) > 10:
        obfuscated_token = raw_token[:6] + "..." + raw_token[-6:]
    else:
        obfuscated_token = "غير معين أو قصير"
        
    # Fetch recent API transactions for template rendering
    from apps.catalog.models import APITransaction
    if store:
        recent_tx_qs = APITransaction.objects.filter(store=store)
    else:
        recent_tx_qs = APITransaction.objects.all()
    if integration:
        recent_tx_qs = recent_tx_qs.filter(Q(integration=integration) | Q(provider=provider_code))
    elif provider_code:
        recent_tx_qs = recent_tx_qs.filter(provider=provider_code)
    recent_transactions = list(recent_tx_qs.order_by('-created_at')[:30])
        
    return render(request, "site/control_apicontrol_dashboard.html", {
        "profile": profile if is_connected else None,
        "is_connected": is_connected,
        "categories": categories,
        "products_count": products_count,
        "alkasr_products": alkasr_products,
        "webhook_url": webhook_url,
        "base_url": base_url,
        "obfuscated_token": obfuscated_token,
        "local_linked_count": local_linked_count,
        "total_purchases_usd": total_purchases_usd,
        "total_sales_usd": total_sales_usd,
        "total_profit_usd": total_profit_usd,
        "total_ops_count": total_ops_count,
        "start_date": start_date_str,
        "end_date": end_date_str,
        "preset": preset,
        "provider_groups": provider_groups,
        "active_integrations": active_integrations,
        "selected_integration": integration or profile_obj,
        "recent_transactions": recent_transactions,
        "connection_error": connection_error,
        "syp_rate": _get_app_syp_currency_and_rates(store)[1],
    })


@support_required
def control_audit_logs(request):
    from apps.common.models import SystemAuditLog
    from django.core.paginator import Paginator
    
    store = getattr(request, "store", None)
    if store:
        logs = SystemAuditLog.objects.filter(actor__store=store).select_related('actor', 'content_type')
    else:
        logs = SystemAuditLog.objects.filter(actor__store__isnull=True).select_related('actor', 'content_type')
        
    # Search and filtering
    q = request.GET.get("q", "").strip()
    if q:
        logs = logs.filter(
            Q(action_type__icontains=q) |
            Q(description__icontains=q) |
            Q(actor__email__icontains=q) |
            Q(reason__icontains=q)
        )
        
    action_filter = request.GET.get("action_type", "").strip()
    if action_filter:
        logs = logs.filter(action_type=action_filter)
        
    # Distinct actions for dropdown
    # We do a quick list scan from the last 1000 logs to prevent heavy queries on large database
    distinct_actions = set(logs[:1000].values_list('action_type', flat=True))
    
    # Paginate logs to 40 per page
    paginator = Paginator(logs, 40)
    page_number = request.GET.get('page')
    page_obj = paginator.get_page(page_number)
    
    return render(request, "site/control_audit_logs.html", {
        "page_obj": page_obj,
        "distinct_actions": sorted(list(distinct_actions)),
        "query": q,
        "action_filter": action_filter
    })


@support_required
def control_api_integrations_list(request):
    from apps.catalog.models import APIIntegration
    from apps.providers.models import ProviderProfile
    from apps.common.tenant_utils import bypass_tenant_filter
    from django.conf import settings
    
    store = getattr(request, "store", None)
    if not store:
        with bypass_tenant_filter():
            # Automatically update any Alkasr VIP / الكسر VIP / ramiqassas to "رقميات"
            APIIntegration.all_objects.filter(name__in=["Alkasr VIP", "الكسر VIP", "الكاسر VIP", "ramiqassas2002@gmail.com"]).update(name="رقميات", provider="alkasr")
            APIIntegration.all_objects.filter(base_url__icontains="alkasr").update(provider="alkasr")
            APIIntegration.all_objects.filter(base_url__icontains="tafa3olcard").update(provider="tafa3olcard")
            APIIntegration.all_objects.filter(name__icontains="تفاعل").update(provider="tafa3olcard")
            
            ProviderProfile.all_objects.filter(provider_name__in=["Alkasr VIP", "الكسر VIP", "الكاسر VIP", "ramiqassas2002@gmail.com"]).update(provider_name="رقميات")
            ProviderProfile.all_objects.filter(base_url__icontains="alkasr").update(provider_name="رقميات")
        integrations = list(APIIntegration.objects.filter(store__isnull=True))
    else:
        # Ensure default Raqamiyat integration exists for this tenant store
        APIIntegration.objects.get_or_create(
            store=store,
            provider="raqamiyat",
            defaults={
                "name": "رقميات (المتجر الأساسي)",
                "base_url": getattr(settings, "SITE_URL", "https://raqamiyatapp.com"),
                "api_token": "INTERNAL_PLATFORM",
                "is_active": True,
                "allow_sub_stores": False,
            }
        )
        integrations = list(APIIntegration.objects.filter(store=store))
        
    return render(request, "site/control_api_integrations_list.html", {
        "integrations": integrations,
        "is_tenant": bool(store),
    })


def _sync_api_integration_to_provider_profile(integration):
    from apps.providers.models import ProviderProfile
    from apps.common.tenant_utils import bypass_tenant_filter
    from django.db.models import Q
    with bypass_tenant_filter():
        is_tafa3ol = "tafa3ol" in (integration.base_url or "").lower() or integration.provider == "tafa3olcard" or "تفاعل" in (integration.name or "")
        q_filter = Q(store=integration.store)
        if is_tafa3ol:
            q_filter &= (Q(base_url__icontains="tafa3ol") | Q(provider_name__icontains="تفاعل"))
        else:
            q_filter &= (Q(base_url__icontains="alkasr") | Q(provider_name__in=["رقميات", "الكاسر VIP", "Alkasr VIP"]))

        profile = ProviderProfile.all_objects.filter(q_filter).first()
        if not profile:
            ProviderProfile.all_objects.create(
                store=integration.store,
                provider_name="رقميات" if (not is_tafa3ol and not integration.store) else integration.name,
                base_url=integration.base_url,
                api_token=integration.api_token,
                is_active=integration.is_active,
            )
        else:
            profile.api_token = integration.api_token
            profile.base_url = integration.base_url
            profile.is_active = integration.is_active
            profile.save(update_fields=["api_token", "base_url", "is_active"])


@support_required
def control_api_integration_create(request):
    from apps.site.forms import APIIntegrationForm
    store = getattr(request, "store", None)
    
    form = APIIntegrationForm(request.POST or None)
    if request.method == "POST" and form.is_valid():
        integration = form.save(commit=False)
        integration.store = store
        if store:
            integration.allow_sub_stores = False
        integration.save()
        _sync_api_integration_to_provider_profile(integration)
        messages.success(request, "تمت إضافة إعدادات ربط الـ API الجديد بنجاح.")
        return redirect("control_api_integrations_list")
        
    return render(request, "site/control_api_integration_form.html", {
        "form": form,
        "title": "إضافة بوابة ربط API جديدة",
    })


@support_required
def control_api_integration_edit(request, pk):
    from apps.catalog.models import APIIntegration
    from apps.site.forms import APIIntegrationForm
    store = getattr(request, "store", None)
    
    try:
        if store:
            integration = APIIntegration.objects.get(pk=pk, store=store)
        else:
            integration = APIIntegration.objects.get(pk=pk)
    except APIIntegration.DoesNotExist:
        messages.error(request, "عذراً، لا تملك الصلاحية لتعديل هذه البوابة.")
        return redirect("control_api_integrations_list")
        
    form = APIIntegrationForm(request.POST or None, instance=integration)
    if request.method == "POST" and form.is_valid():
        saved_integ = form.save()
        _sync_api_integration_to_provider_profile(saved_integ)
        messages.success(request, "تم تحديث إعدادات الربط بنجاح.")
        return redirect("control_api_integrations_list")
        
    return render(request, "site/control_api_integration_form.html", {
        "form": form,
        "title": "تعديل بوابة ربط API",
        "integration": integration,
    })


@support_required
def control_api_integration_delete(request, pk):
    from apps.catalog.models import APIIntegration
    store = getattr(request, "store", None)
    
    try:
        if store:
            integration = APIIntegration.objects.get(pk=pk, store=store)
        else:
            integration = APIIntegration.objects.get(pk=pk)
        
        if integration.provider == "raqamiyat":
            messages.error(request, "لا يمكن حذف بوابة رقميات لأنها البوابة الافتراضية للمتجر.")
            return redirect("control_api_integrations_list")

        name = integration.name
        integration.delete()
        messages.success(request, f"تم حذف بوابة الربط '{name}' بنجاح.")
    except APIIntegration.DoesNotExist:
        messages.error(request, "بوابة الربط غير موجودة أو لا تملك صلاحية حذفها.")
        
    return redirect("control_api_integrations_list")


@admin_required
def control_system_updates(request):
    """
    Control dashboard view to display system versions (Git commits),
    status against remote origin, and allow rollbacks to previous versions or updates to latest master.
    """
    if getattr(request, "store", None):
        messages.error(request, "غير مسموح للمتاجر الفرعية الوصول لإعدادات تحديثات النظام.")
        return redirect("control_dashboard")
    from apps.accounts.models import User
    if not (request.user.role == User.Role.SUPER_ADMIN or request.user.is_superuser):
        messages.error(request, "عذراً، هذه الصفحة مخصصة للمدير العام فقط.")
        return redirect("control_dashboard")

    import subprocess
    import re
    from django.core.cache import cache
    from apps.common.auto_deploy import get_remote_commit_sha

    if request.method == "POST":
        action = request.POST.get("action")
        
        if action == "rollback":
            commit_hash = request.POST.get("commit_hash", "").strip()
            if not commit_hash or not re.match(r"^[0-9a-fA-F]{7,40}$", commit_hash):
                messages.error(request, "معرف الإصدار غير صالح.")
                return redirect("control_system_updates")
            
            try:
                # Pause auto_deploy so it won't overwrite the rollback
                cache.set("auto_deploy_paused", True, None)
                cache.delete("github_remote_master_sha")
                
                cmd = f"git config --global --add safe.directory '*' && git reset --hard {commit_hash} && python manage.py migrate --noinput && python manage.py collectstatic --noinput"
                proc = subprocess.run(cmd, shell=True, cwd=str(settings.BASE_DIR), capture_output=True, text=True, timeout=120)
                if proc.returncode == 0:
                    messages.success(request, f"تم التراجع بنجاح إلى الإصدار ({commit_hash[:7]}). جاري إعادة تشغيل الخادم لتطبيق التغييرات...")
                    from apps.common.auto_deploy import restart_process_soon
                    restart_process_soon()
                else:
                    messages.error(request, f"فشل التراجع: {proc.stderr[:300]}")
            except Exception as e:
                messages.error(request, f"حدث خطأ أثناء تنفيذ التراجع: {str(e)}")
            return redirect("control_system_updates")

        elif action == "update_latest":
            try:
                from apps.common.auto_deploy import apply_git_update
                cache.delete("github_remote_master_sha")
                cache.delete("system_update_status_summary")
                success, output = apply_git_update()
                if success:
                    messages.success(request, "تم تحديث النظام وتطبيقه بنجاح إلى أحدث إصدار من Master! جاري إعادة تشغيل الخادم لتطبيق التغييرات...")
                else:
                    messages.error(request, f"فشل التحديث إلى Master: {output[:300]}")
            except Exception as e:
                messages.error(request, f"حدث خطأ أثناء التحديث: {str(e)}")
            next_url = request.POST.get("next")
            if next_url and next_url.startswith("/"):
                return redirect(next_url)
            return redirect("control_system_updates")

        elif action == "restart_server":
            try:
                from apps.common.auto_deploy import restart_process_soon
                restart_process_soon()
                messages.success(request, "جاري إعادة تشغيل حاوية خادم التطبيق (Restart Server)... سيعود الموقع للعمل خلال ثوانٍ معدودة.")
            except Exception as e:
                messages.error(request, f"حدث خطأ أثناء إعادة التشغيل: {str(e)}")
            return redirect("control_system_updates")

        elif action in ("toggle_auto_deploy", "toggle_pause"):
            from apps.common.auto_deploy import is_auto_deploy_enabled, set_auto_deploy_enabled
            current_status = is_auto_deploy_enabled()
            new_status = not current_status
            set_auto_deploy_enabled(new_status)
            if new_status:
                messages.success(request, "تم تشغيل ميزة التحديث التلقائي الفوري بنجاح. سيتم فحص وتطبيق أي تحديث جديد على Master فوراً.")
            else:
                messages.warning(request, "تم إيقاف ميزة التحديث التلقائي الفوري. لن يتم تطبيق أي تحديث إلا يدوياً عبر زر التحديث.")
            next_url = request.POST.get("next")
            if next_url and next_url.startswith("/"):
                return redirect(next_url)
            return redirect("control_system_updates")

    # Read current state
    from apps.common.auto_deploy import get_local_commit_sha
    current_hash = get_local_commit_sha() or ""
    if not current_hash:
        try:
            res = subprocess.run(["git", "rev-parse", "HEAD"], cwd=str(settings.BASE_DIR), capture_output=True, text=True, timeout=5)
            if res.returncode == 0:
                current_hash = res.stdout.strip()
        except Exception:
            pass

    commits = []
    try:
        res = subprocess.run(
            ["git", "log", "-n", "30", "--pretty=format:%H|%h|%an|%ad|%s", "--date=iso"],
            cwd=str(settings.BASE_DIR),
            capture_output=True,
            text=True,
            timeout=10
        )
        if res.returncode == 0:
            for line in res.stdout.strip().split("\n"):
                if line:
                    parts = line.split("|", 4)
                    if len(parts) == 5:
                        c_hash = parts[0]
                        commits.append({
                            "full_hash": c_hash,
                            "short_hash": parts[1],
                            "author": parts[2],
                            "date": parts[3],
                            "message": parts[4],
                            "is_current": c_hash == current_hash,
                        })
    except Exception as e:
        logger.error(f"Error fetching git log: {e}")

    bypass_cache = bool(request.GET.get("refresh"))
    if bypass_cache:
        cache.delete("github_remote_master_sha")
        messages.info(request, "تم تحديث بيانات الاتصال بـ GitHub مباشرة.")

    from apps.common.auto_deploy import is_auto_deploy_enabled
    remote_sha = get_remote_commit_sha(bypass_cache=bypass_cache)
    auto_deploy_enabled = is_auto_deploy_enabled()
    is_paused = not auto_deploy_enabled

    if remote_sha and current_hash:
        is_up_to_date = bool(remote_sha.strip().lower() == current_hash.strip().lower())
    else:
        is_up_to_date = None

    context = {
        "current_hash": current_hash,
        "short_current_hash": current_hash[:7] if current_hash else "",
        "remote_sha": remote_sha,
        "short_remote_sha": remote_sha[:7] if remote_sha else "",
        "is_up_to_date": is_up_to_date,
        "has_update": bool(remote_sha and current_hash and not is_up_to_date),
        "has_remote": bool(remote_sha),
        "commits": commits,
        "is_paused": is_paused,
        "auto_deploy_enabled": auto_deploy_enabled,
    }
    return render(request, "site/control_system_updates.html", context)


# ==============================================================================
# --- COMMERCIAL & SHAM CASH COMPLIANCE MANAGEMENT VIEWS ---
# ==============================================================================

@support_required
def control_compliance_dashboard(request):
    """
    Centralized administrative control center for Commercial Register & Payment Compliance (Sham Cash).
    Provides safe visibility toggling, risk-level classifications, audit logging,
    and bulk visibility control without deleting records.
    """
    from django.core.paginator import Paginator
    from django.utils import timezone
    from apps.catalog.models import Product, Category
    from apps.stores.models import Store
    from apps.common.models import SystemAuditLog
    from apps.common.services import log_system_action

    tab = request.GET.get("tab", "products")  # products, categories, stores, audit
    q = request.GET.get("q", "").strip()
    status_filter = request.GET.get("status", "").strip()
    category_type_filter = request.GET.get("compliance_cat", "").strip()

    if request.method == "POST":
        action = request.POST.get("action")
        target_type = request.POST.get("target_type")  # product, category, store
        target_id = request.POST.get("target_id")
        reason = request.POST.get("reason", "").strip()
        new_status = request.POST.get("compliance_status", "").strip()
        visibility_action = request.POST.get("visibility_action")  # hide, show, set_status

        now = timezone.now()

        if action == "single_toggle":
            target_obj = None
            if target_type == "product":
                target_obj = Product.all_objects.filter(id=target_id).first()
            elif target_type == "category":
                target_obj = Category.all_objects.filter(id=target_id).first()
            elif target_type == "store":
                target_obj = Store.objects.filter(id=target_id).first()

            if target_obj:
                old_visible = target_obj.is_publicly_visible
                old_status = target_obj.compliance_status
                old_reason = target_obj.hide_reason

                if visibility_action == "hide":
                    target_obj.is_publicly_visible = False
                    if new_status:
                        target_obj.compliance_status = new_status
                    elif target_obj.compliance_status == "compliant":
                        target_obj.compliance_status = "hidden_admin"
                    target_obj.hide_reason = reason or "تم الإخفاء بواسطة الإدارة لغايات الامتثال"
                    target_obj.hidden_by = request.user
                    target_obj.hidden_at = now
                    target_obj.save()
                    log_system_action(
                        actor=request.user,
                        action_type=f"compliance_hide_{target_type}",
                        target=target_obj,
                        description=f"إخفاء آمن للعنصر [{target_obj.name}] عن الواجهة العامة والكتالوج",
                        before_state={"is_publicly_visible": old_visible, "compliance_status": old_status},
                        after_state={"is_publicly_visible": False, "compliance_status": target_obj.compliance_status},
                        reason=target_obj.hide_reason,
                    )
                    messages.success(request, f"تم إخفاء [{target_obj.name}] بنجاح وأمان عن العرض العام.")

                elif visibility_action == "show":
                    target_obj.is_publicly_visible = True
                    if new_status:
                        target_obj.compliance_status = new_status
                    target_obj.hidden_by = request.user
                    target_obj.hidden_at = now
                    target_obj.save()
                    log_system_action(
                        actor=request.user,
                        action_type=f"compliance_show_{target_type}",
                        target=target_obj,
                        description=f"إعادة إظهار العنصر [{target_obj.name}] في الواجهة العامة والكتالوج",
                        before_state={"is_publicly_visible": old_visible, "compliance_status": old_status},
                        after_state={"is_publicly_visible": True, "compliance_status": target_obj.compliance_status},
                        reason=reason or "إعادة إظهار يدوية",
                    )
                    messages.success(request, f"تمت إعادة إظهار [{target_obj.name}] في الواجهة العامة بنجاح.")

                elif visibility_action == "update_status":
                    if new_status:
                        target_obj.compliance_status = new_status
                    if reason:
                        target_obj.hide_reason = reason
                    if target_type == "product" and request.POST.get("compliance_category"):
                        target_obj.compliance_category = request.POST.get("compliance_category")
                    target_obj.hidden_by = request.user
                    target_obj.hidden_at = now
                    target_obj.save()
                    log_system_action(
                        actor=request.user,
                        action_type=f"compliance_update_{target_type}",
                        target=target_obj,
                        description=f"تحديث تصنيف الامتثال للعنصر [{target_obj.name}] إلى {target_obj.compliance_status}",
                        before_state={"compliance_status": old_status, "reason": old_reason},
                        after_state={"compliance_status": target_obj.compliance_status, "reason": target_obj.hide_reason},
                        reason=reason,
                    )
                    messages.success(request, f"تم تحديث بيانات الامتثال للعنصر [{target_obj.name}] بنجاح.")

            return redirect(f"{request.path}?tab={tab}")

        elif action == "bulk_category_type_control":
            # Bulk action based on compliance category (e.g. hide all gaming topups or all financial items)
            comp_cat = request.POST.get("bulk_comp_cat")
            bulk_visible = request.POST.get("bulk_visible") == "1"
            bulk_reason = request.POST.get("bulk_reason", "").strip() or "تعديل جماعي لحالة الظهور حسب نوع الامتثال"
            
            if comp_cat:
                p_qs = Product.all_objects.filter(compliance_category=comp_cat)
                updated_count = p_qs.count()
                p_qs.update(
                    is_publicly_visible=bulk_visible,
                    hide_reason=bulk_reason if not bulk_visible else "",
                    hidden_by=request.user,
                    hidden_at=now,
                )
                log_system_action(
                    actor=request.user,
                    action_type="compliance_bulk_category_toggle",
                    description=f"تعديل جماعي لظهور فئة الامتثال ({comp_cat}) - الحالة الجديدة: {'ظاهر' if bulk_visible else 'مخفي'} لـ {updated_count} منتج",
                    reason=bulk_reason,
                )
                messages.success(request, f"تم تطبيق الإجراء الجماعي على {updated_count} منتج بنجاح.")
            return redirect(f"{request.path}?tab=products")

    # Metrics Overview
    total_products = Product.all_objects.count()
    visible_products = Product.all_objects.filter(is_publicly_visible=True).count()
    hidden_products = Product.all_objects.filter(is_publicly_visible=False).count()
    compliant_products = Product.all_objects.filter(compliance_status="compliant").count()
    under_review_products = Product.all_objects.filter(compliance_status="under_review").count()
    non_compliant_products = Product.all_objects.filter(compliance_status="non_compliant").count()

    total_categories = Category.all_objects.count()
    visible_categories = Category.all_objects.filter(is_publicly_visible=True).count()
    hidden_categories = Category.all_objects.filter(is_publicly_visible=False).count()

    total_stores = Store.objects.count()
    visible_stores = Store.objects.filter(is_publicly_visible=True).count()
    hidden_stores = Store.objects.filter(is_publicly_visible=False).count()

    # Data lists with pagination
    page_obj = None
    if tab == "products":
        qs = Product.all_objects.select_related("category", "store", "hidden_by").order_by("-updated_at")
        if q:
            qs = qs.filter(Q(name__icontains=q) | Q(category__name__icontains=q) | Q(hide_reason__icontains=q))
        if status_filter:
            if status_filter in ("visible", "hidden"):
                qs = qs.filter(is_publicly_visible=(status_filter == "visible"))
            else:
                qs = qs.filter(compliance_status=status_filter)
        if category_type_filter:
            qs = qs.filter(compliance_category=category_type_filter)
        paginator = Paginator(qs, 30)
        page_obj = paginator.get_page(request.GET.get("page"))

    elif tab == "categories":
        qs = Category.all_objects.select_related("store", "parent", "hidden_by").order_by("sort_order", "name")
        if q:
            qs = qs.filter(Q(name__icontains=q) | Q(hide_reason__icontains=q))
        if status_filter:
            if status_filter in ("visible", "hidden"):
                qs = qs.filter(is_publicly_visible=(status_filter == "visible"))
            else:
                qs = qs.filter(compliance_status=status_filter)
        paginator = Paginator(qs, 30)
        page_obj = paginator.get_page(request.GET.get("page"))

    elif tab == "stores":
        qs = Store.objects.select_related("owner", "hidden_by").order_by("-created_at")
        if q:
            qs = qs.filter(Q(name__icontains=q) | Q(subdomain__icontains=q) | Q(hide_reason__icontains=q))
        if status_filter:
            if status_filter in ("visible", "hidden"):
                qs = qs.filter(is_publicly_visible=(status_filter == "visible"))
            else:
                qs = qs.filter(compliance_status=status_filter)
        paginator = Paginator(qs, 30)
        page_obj = paginator.get_page(request.GET.get("page"))

    elif tab == "audit":
        qs = SystemAuditLog.objects.filter(action_type__startswith="compliance_").select_related("actor").order_by("-created_at")
        if q:
            qs = qs.filter(Q(description__icontains=q) | Q(reason__icontains=q) | Q(actor__email__icontains=q))
        paginator = Paginator(qs, 30)
        page_obj = paginator.get_page(request.GET.get("page"))

    return render(request, "site/control_compliance_dashboard.html", {
        "tab": tab,
        "query": q,
        "status_filter": status_filter,
        "category_type_filter": category_type_filter,
        "page_obj": page_obj,
        "total_products": total_products,
        "visible_products": visible_products,
        "hidden_products": hidden_products,
        "compliant_products": compliant_products,
        "under_review_products": under_review_products,
        "non_compliant_products": non_compliant_products,
        "total_categories": total_categories,
        "visible_categories": visible_categories,
        "hidden_categories": hidden_categories,
        "total_stores": total_stores,
        "visible_stores": visible_stores,
        "hidden_stores": hidden_stores,
        "compliance_categories_choices": Product._meta.get_field("compliance_category").choices,
        "compliance_status_choices": Product._meta.get_field("compliance_status").choices,
    })


# ==========================================
# --- SESSION CART & CHECKOUT VIEWS ---
# ==========================================

def get_active_gateway_methods(store=None):
    """Return list of active payment gateways with friendly Arabic names and logos."""
    gateway_methods = []
    from apps.payments.models import PaymentGatewayIntegration, PaymentMethod
    from apps.common.tenant_utils import bypass_tenant_filter
    seen_gw_ids = set()
    seen_providers = set()

    with bypass_tenant_filter():
        all_active_gateways = list(PaymentGatewayIntegration.all_objects.filter(is_active=True))
        if store:
            store_gws = [g for g in all_active_gateways if g.store_id == store.id]
            global_gws = [g for g in all_active_gateways if not g.store_id]
            gateways_to_evaluate = store_gws + global_gws
        else:
            gateways_to_evaluate = [g for g in all_active_gateways if not g.store_id]
            if not gateways_to_evaluate:
                gateways_to_evaluate = all_active_gateways

        for gw in gateways_to_evaluate:
            if gw.id in seen_gw_ids or gw.provider in seen_providers:
                continue
            seen_gw_ids.add(gw.id)
            seen_providers.add(gw.provider)

            pm = PaymentMethod.all_objects.filter(gateway=gw, is_active=True).first()

            if gw.provider in ("sham_cash", "shamcash"):
                default_gw_name = "شام كاش"
            elif gw.provider in ("paymera", "direct_paymera"):
                default_gw_name = "بيميرا"
            elif gw.provider in ("mtn_pay", "mtn"):
                default_gw_name = "Cash Mobile"
            elif gw.provider in ("syriatel_cash", "syriatel"):
                default_gw_name = "سيريتل كاش"
            else:
                default_gw_name = gw.get_provider_display() or gw.name

            gw_name = (
                default_gw_name
                if (not gw.name or any(ch in gw.name for ch in ['\ufffd', '?']))
                else gw.name
            )
            if gw.provider in ("mtn_pay", "mtn") and ("MTNPay" in gw_name or "إم تي إن" in gw_name):
                gw_name = "Cash Mobile"

            gw_logo = ""
            if gw.logo:
                try:
                    if gw.logo.name and "shamcash.svg" not in gw.logo.name:
                        gw_logo = gw.logo.url
                except Exception:
                    pass
            if not gw_logo and pm and pm.logo:
                try:
                    if pm.logo.name and "shamcash.svg" not in pm.logo.name:
                        gw_logo = pm.logo.url
                except Exception:
                    pass
            if not gw_logo and getattr(gw, "logo_url", None):
                gw_logo = gw.logo_url
            if not gw_logo and pm and getattr(pm, "logo_url", None):
                gw_logo = pm.logo_url

            gateway_methods.append({
                "id": f"gateway:{gw.id}",
                "code": "sham_cash" if gw.provider in ("sham_cash", "shamcash") else ("paymera" if gw.provider in ("paymera", "direct_paymera") else ("mtn_pay" if gw.provider in ("mtn_pay", "mtn") else gw.provider)),
                "name": gw_name,
                "provider_name": gw.get_provider_display(),
                "logo": gw_logo,
                "is_coming_soon": bool(gw.is_coming_soon),
                "is_maintenance_mode": bool(gw.is_maintenance_mode),
                "is_unavailable": gw.is_temporarily_unavailable,
                "unavailable_label": gw.unavailable_badge_label,
                "fee_percent": float(getattr(gw, "deposit_fee_percent", 0) or 0),
            })
    return gateway_methods


def cart_view(request):
    """Render the dedicated shopping cart & checkout summary page."""
    import json as _json
    from apps.site.context_processors import _build_cart_context
    from apps.common.models import Currency
    from apps.accounts.models import KYCSettings
    from apps.orders.syria_shipping import build_governorates_payload
    cart_ctx = _build_cart_context(request)
    store = getattr(request, "store", None)
    cart_ctx["gateway_methods"] = get_active_gateway_methods(store=store)
    syp_curr = Currency.all_objects.filter(code="SYP", is_active=True).first()
    syp_rate_val = float(syp_curr.buy_rate) if (syp_curr and syp_curr.buy_rate) else 15000.0
    cart_ctx["syp_rate"] = syp_rate_val
    cart_ctx["has_physical_items"] = bool(cart_ctx.get("cart_items"))
    try:
        ship_overrides = KYCSettings.get_settings().governorate_shipping_fees
    except Exception:
        ship_overrides = {}
    cart_ctx["shipping_governorates_json"] = _json.dumps(build_governorates_payload(ship_overrides, syp_rate=syp_rate_val), ensure_ascii=False)
    cart_ctx["saved_checkout_prefs_json"] = _json.dumps(_get_checkout_prefs(request), ensure_ascii=False)
    cart_items_list = cart_ctx.get("cart_items") or []
    cart_ctx["first_cart_variant_id"] = str(cart_items_list[0].get("variant_id", "")) if cart_items_list else ""
    return render(request, "site/cart.html", cart_ctx)


def cart_add_view(request):
    """Add a product/variant to the session cart with server-side stock & price validation."""
    if request.method != "POST":
        return redirect("cart_detail")

    product_id = (request.POST.get("product_id") or "").strip()
    variant_id = (request.POST.get("variant_id") or "").strip()
    qty_str = (request.POST.get("quantity") or "1").strip()
    is_ajax = request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("ajax") == "1"

    try:
        qty = int(qty_str)
        if qty < 1:
            qty = 1
    except (ValueError, TypeError):
        qty = 1

    variant = None
    product = None

    if variant_id and variant_id != "default":
        variant = ProductVariant.all_objects.filter(
            pk=variant_id,
            is_active=True,
            product__is_active=True,
            product__is_publicly_visible=True,
        ).select_related("product").first()
        if variant:
            product = variant.product

    if not variant and product_id:
        product = Product.all_objects.filter(
            pk=product_id,
            is_active=True,
            is_publicly_visible=True,
        ).prefetch_related("variants").first()
        if product:
            variant = product.variants.filter(is_active=True, is_temporarily_disabled=False).order_by("sort_order", "price").first()

    if not product or not variant or product.is_out_of_stock or variant.is_temporarily_disabled:
        err = "هذا المنتج غير متوفر للإضافة إلى السلة حالياً."
        if is_ajax:
            return JsonResponse({"success": False, "error": err}, status=400)
        messages.error(request, err)
        return redirect(request.META.get("HTTP_REFERER") or "catalog")

    raw_cart = request.session.get("rq_cart")
    if not isinstance(raw_cart, dict):
        raw_cart = {}

    v_key = str(variant.id)
    existing_qty = int(raw_cart.get(v_key, {}).get("quantity", 0))
    new_qty = existing_qty + qty

    if product.track_inventory and product.quantity > 0 and new_qty > product.quantity:
        new_qty = product.quantity
        if existing_qty >= product.quantity:
            err = f"الحد الأقصى المتوفر في المخزون لهذا المنتج هو {product.quantity}."
            if is_ajax:
                return JsonResponse({"success": False, "error": err}, status=400)
            messages.warning(request, err)
            return redirect("cart_detail")

    metadata = dict(raw_cart.get(v_key, {}).get("metadata", {}))
    for k in request.POST:
        if k.startswith("custom_"):
            metadata[k.replace("custom_", "")] = request.POST.get(k)

    raw_cart[v_key] = {
        "product_id": str(product.id),
        "variant_id": v_key,
        "quantity": new_qty,
        "metadata": metadata,
    }
    request.session["rq_cart"] = raw_cart
    request.session.modified = True

    from apps.site.context_processors import _build_cart_context
    cart_ctx = _build_cart_context(request)

    msg = f"تمت إضافة «{product.name}» إلى السلة بنجاح."
    if is_ajax:
        return JsonResponse({
            "success": True,
            "message": msg,
            "cart_items_count": cart_ctx["cart_items_count"],
            "cart_total": str(cart_ctx["cart_total"]),
        })
    messages.success(request, msg)
    next_url = request.POST.get("next") or ""
    if next_url and _is_safe_redirect(next_url, request):
        return redirect(next_url)
    return redirect("cart_detail")


def cart_update_view(request):
    """Update item quantity in session cart with stock validation."""
    if request.method != "POST":
        return redirect("cart_detail")

    variant_id = (request.POST.get("variant_id") or "").strip()
    action = (request.POST.get("action") or "").strip()
    qty_str = (request.POST.get("quantity") or "").strip()
    is_ajax = request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("ajax") == "1"

    raw_cart = request.session.get("rq_cart")
    if not isinstance(raw_cart, dict) or variant_id not in raw_cart:
        if is_ajax:
            return JsonResponse({"success": False, "error": "العنصر غير موجود في السلة."}, status=404)
        return redirect("cart_detail")

    current_qty = int(raw_cart[variant_id].get("quantity", 1))
    if action == "inc":
        new_qty = current_qty + 1
    elif action == "dec":
        new_qty = current_qty - 1
    else:
        try:
            new_qty = int(qty_str)
        except (ValueError, TypeError):
            new_qty = current_qty

    if new_qty <= 0:
        raw_cart.pop(variant_id, None)
    else:
        variant = ProductVariant.all_objects.filter(pk=variant_id).select_related("product").first()
        if variant and variant.product and variant.product.track_inventory and variant.product.quantity > 0:
            new_qty = min(new_qty, variant.product.quantity)
        raw_cart[variant_id]["quantity"] = max(1, min(new_qty, 99))

    request.session["rq_cart"] = raw_cart
    request.session.modified = True

    from apps.site.context_processors import _build_cart_context
    cart_ctx = _build_cart_context(request)

    if is_ajax:
        return JsonResponse({
            "success": True,
            "cart_items_count": cart_ctx["cart_items_count"],
            "cart_total": str(cart_ctx["cart_total"]),
        })
    return redirect("cart_detail")


def cart_remove_view(request):
    """Remove an item (or clear all items) from the session cart."""
    if request.method != "POST":
        return redirect("cart_detail")

    variant_id = (request.POST.get("variant_id") or "").strip()
    is_ajax = request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("ajax") == "1"

    raw_cart = request.session.get("rq_cart")
    if isinstance(raw_cart, dict):
        if variant_id == "all":
            raw_cart.clear()
        else:
            raw_cart.pop(variant_id, None)
        request.session["rq_cart"] = raw_cart
        request.session.modified = True

    from apps.site.context_processors import _build_cart_context
    cart_ctx = _build_cart_context(request)

    if is_ajax:
        return JsonResponse({
            "success": True,
            "cart_items_count": cart_ctx["cart_items_count"],
            "cart_total": str(cart_ctx["cart_total"]),
        })
    messages.info(request, "تم تحديث سلة المشتريات.")
    return redirect("cart_detail")


@login_required
def cart_checkout_view(request):
    """Process checkout for items in the session cart with support for:
    1. Raqamiyat Wallet (محفظة رقميات)
    2. Sham Cash (شام كاش)
    3. Paymera (بيميرا)
    4. Other active electronic payment gateways.
    """
    if request.method != "POST":
        return redirect("cart_detail")

    from apps.site.context_processors import _build_cart_context
    from apps.orders.services import create_order, create_pending_gateway_order, create_pending_gateway_cart_order
    import time as _time

    cart_ctx = _build_cart_context(request)
    cart_items = cart_ctx["cart_items"]
    cart_total = cart_ctx["cart_total"]

    if not cart_items:
        messages.error(request, "سلة المشتريات فارغة.")
        return redirect("catalog")

    # Duplicate click protection (3-second cooldown)
    now_ts = _time.time()
    last_checkout_ts = float(request.session.get("last_cart_checkout_ts", 0))
    if (now_ts - last_checkout_ts) < 3.0:
        messages.warning(request, "جاري معالجة طلبك بالفعل، يرجى عدم الضغط المتكرر.")
        return redirect("dashboard_orders")

    shipping_name, shipping_phone, shipping_address, shipping_fee_usd, ship_meta = _resolve_web_shipping_and_save(request, request.POST)
    coupon_code = (request.POST.get("coupon_code") or "").strip()
    coupon_obj = None
    cart_discount_usd = Decimal("0.00")
    if coupon_code and cart_items:
        try:
            from apps.orders.services import validate_coupon
            first_var = ProductVariant.objects.filter(id=cart_items[0].get("variant_id")).first()
            coupon_obj = Coupon.objects.filter(code__iexact=coupon_code).first()
            if coupon_obj and first_var:
                cart_discount_usd = validate_coupon(coupon_obj, request.user, first_var, subtotal=cart_total)
        except Exception:
            coupon_obj = None
            cart_discount_usd = Decimal("0.00")

    needs_shipping = bool(cart_items)
    if needs_shipping:
        if not shipping_name:
            shipping_name = getattr(request.user, "display_name", "") or getattr(request.user, "email", "") or "عميل رقميات"
        if not shipping_phone:
            shipping_phone = getattr(request.user, "phone_number", "") or getattr(request.user, "phone", "") or ""
        if not shipping_address:
            if ship_meta.get("shipping_lat") and ship_meta.get("shipping_lng"):
                shipping_address = "سوريا — موقع محدد على الخريطة"
            else:
                shipping_address = "سوريا — حسب التواصل"

    payment_method = (request.POST.get("payment_method") or "wallet").strip()
    is_direct_gateway = (payment_method != "wallet")

    request.session["last_cart_checkout_ts"] = now_ts

    if is_direct_gateway:
        from apps.payments.models import PaymentGatewayIntegration, PaymentMethod
        from apps.common.tenant_utils import bypass_tenant_filter
        from apps.payments.gateways import gateway_for, PaymentGatewayError
        import uuid as _uuid

        def _is_valid_uuid(val):
            try:
                _uuid.UUID(str(val))
                return True
            except Exception:
                return False

        selected_gateway = None
        req_store = getattr(request, "store", None)
        gw_filter = {"store": req_store} if req_store else {"store__isnull": True}
        with bypass_tenant_filter():
            if payment_method.startswith("gateway:"):
                gw_val = payment_method.split(":", 1)[1]
                if _is_valid_uuid(gw_val):
                    selected_gateway = PaymentGatewayIntegration.all_objects.filter(pk=gw_val, is_active=True, **gw_filter).first()
                if not selected_gateway:
                    selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=gw_val, is_active=True, **gw_filter).first()
            elif payment_method.startswith("method:"):
                pm_id = payment_method.split(":", 1)[1]
                if _is_valid_uuid(pm_id):
                    pm = PaymentMethod.all_objects.filter(pk=pm_id, is_active=True, **gw_filter).first()
                    if pm and pm.gateway and pm.gateway.is_active:
                        selected_gateway = pm.gateway
            else:
                selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=payment_method, is_active=True, **gw_filter).first()
                if not selected_gateway and _is_valid_uuid(payment_method):
                    selected_gateway = PaymentGatewayIntegration.all_objects.filter(pk=payment_method, is_active=True, **gw_filter).first()
                if not selected_gateway:
                    if payment_method in ("paymera", "direct_paymera"):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.PAYMERA, is_active=True, **gw_filter).first()
                    elif payment_method in ("sham_cash", "shamcash", "direct_sham_cash"):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.SHAM_CASH, is_active=True, **gw_filter).first()
                    elif payment_method in ("mtn_pay", "mtn", "direct_mtn_pay"):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.MTN_PAY, is_active=True, **gw_filter).first()
                    elif payment_method in ("syriatel_cash", "syriatel", "direct_syriatel_cash"):
                        selected_gateway = PaymentGatewayIntegration.all_objects.filter(provider=PaymentGatewayIntegration.Provider.SYRIATEL_CASH, is_active=True, **gw_filter).first()

        if not selected_gateway:
            messages.error(request, "بوابة الدفع الإلكتروني المحددة غير مفعلة حالياً.")
            return redirect("cart_detail")

        if selected_gateway.is_temporarily_unavailable:
            messages.error(request, selected_gateway.unavailable_message)
            return redirect("cart_detail")

        gateway_curr = (request.POST.get("gateway_currency") or request.POST.get("shamcash_currency") or "SYP").strip().upper()
        if gateway_curr not in ("USD", "SYP"):
            gateway_curr = "SYP"

        try:
            if len(cart_items) == 1:
                item = cart_items[0]
                order_metadata = dict(item.get("metadata") or {})
                order_metadata["gateway_currency"] = gateway_curr
                order_metadata["selected_currency"] = gateway_curr
                order_metadata.update(ship_meta)
                order = create_pending_gateway_order(
                    customer=request.user,
                    variant_id=item["variant_id"],
                    quantity=item["quantity"],
                    fulfillment_data={},
                    coupon=coupon_obj,
                    metadata=order_metadata,
                    shipping_name=shipping_name,
                    shipping_phone=shipping_phone,
                    shipping_address=shipping_address,
                    shipping_fee=shipping_fee_usd,
                    gateway_code=selected_gateway.provider,
                    exact_unit_price=item.get("unit_price"),
                )
            else:
                cart_meta = dict(ship_meta)
                if coupon_obj and cart_discount_usd > Decimal("0.00"):
                    cart_meta["coupon_code"] = coupon_obj.code
                    cart_meta["coupon_discount_usd"] = float(cart_discount_usd)
                order = create_pending_gateway_cart_order(
                    customer=request.user,
                    cart_items=cart_items,
                    shipping_name=shipping_name,
                    shipping_phone=shipping_phone,
                    shipping_address=shipping_address,
                    gateway_code=selected_gateway.provider,
                    gateway_currency=gateway_curr,
                    metadata=cart_meta,
                    shipping_fee=shipping_fee_usd,
                )

            gw_instance = gateway_for(selected_gateway)
            gw_res = gw_instance.create_order_payment(order, request=request)
            payment_url = gw_res.get("url")
            if not payment_url:
                raise PaymentGatewayError("لم يتم استلام رابط الدفع من بوابة الدفع، يرجى المحاولة لاحقاً.")
            if gw_instance.code == "sham_cash":
                from apps.payments.views_shamcash import resolve_shamcash_client_redirect_url
                payment_url = resolve_shamcash_client_redirect_url(request, payment_url)

            request.session["rq_cart"] = {}
            request.session.modified = True

            if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                return JsonResponse({"success": True, "redirect_url": payment_url, "order_id": str(order.id)})
            return redirect(payment_url)

        except Exception as e:
            if request.headers.get('x-requested-with') == 'XMLHttpRequest' or request.POST.get('ajax') == '1':
                return JsonResponse({"success": False, "error": str(e)}, status=400)
            messages.error(request, f"خطأ في معالجة بوابة الدفع: {str(e)}")
            return redirect("cart_detail")

    else:
        wallet = getattr(request.user, "wallet", None)
        effective_cart_needed = max(Decimal("0.00"), cart_total - cart_discount_usd) + shipping_fee_usd
        if not wallet or wallet.available_balance < effective_cart_needed:
            missing = effective_cart_needed - (wallet.available_balance if wallet else Decimal("0.00"))
            messages.error(
                request,
                f"رصيد محفظتك غير كافٍ. المبلغ المطلوب إضافته لإتمام الطلب يعادل {missing:,.2f} $. يمكنك اختيار الدفع مباشرة عبر البوابات الإلكترونية."
            )
            return redirect("cart_detail")

        created_orders = []
        try:
            for idx_item, item in enumerate(cart_items):
                item_meta = dict(item.get("metadata") or {})
                item_meta.update(ship_meta)
                item_ship_fee = shipping_fee_usd if idx_item == 0 else Decimal("0.00")
                item_coupon = coupon_obj if idx_item == 0 else None
                order = create_order(
                    customer=request.user,
                    variant_id=item["variant_id"],
                    quantity=item["quantity"],
                    coupon=item_coupon,
                    metadata=item_meta,
                    shipping_name=shipping_name,
                    shipping_phone=shipping_phone,
                    shipping_address=shipping_address,
                    shipping_fee=item_ship_fee,
                )
                created_orders.append(order)

            request.session["rq_cart"] = {}
            request.session.modified = True
            messages.success(request, f"تم تأكيد وشراء {len(created_orders)} طلب بنجاح وخصم المبلغ من محفظتك!")
            if len(created_orders) == 1:
                return redirect(f"{reverse('dashboard_order_detail', kwargs={'pk': created_orders[0].id})}?new=1")
            return redirect("dashboard_orders")
        except Exception as e:
            messages.error(request, f"تعذر إتمام الطلب: {str(e)}")
            return redirect("cart_detail")


@admin_required
def control_quick_amounts(request):
    """Admin view to manage (add/delete/reset) quick deposit chips per currency."""
    from apps.accounts.models import KYCSettings
    from apps.common.models import Currency
    from django.http import JsonResponse
    
    settings_obj = KYCSettings.get_settings()
    currencies = Currency.all_objects.filter(is_active=True).order_by("display_order", "code")
    
    if request.method == "POST":
        action = request.POST.get("action", "")
        currency_code = request.POST.get("currency_code", "").upper().strip()
        current_data = dict(settings_obj.get_quick_amounts())
        is_ajax = request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("is_ajax") == "1"

        if action == "add":
            try:
                amt = float(request.POST.get("amount", 0))
                if amt <= 0:
                    raise ValueError("المبلغ يجب أن يكون أكبر من 0")
                amt_val = int(amt) if amt.is_integer() else amt
                lst = list(current_data.get(currency_code, []))
                if amt_val not in lst:
                    lst.append(amt_val)
                    lst.sort()
                current_data[currency_code] = lst
                settings_obj.quick_deposit_amounts = current_data
                settings_obj.save(update_fields=["quick_deposit_amounts", "updated_at"])
                if is_ajax:
                    return JsonResponse({"status": "ok", "message": f"تمت إضافة الفئة {amt_val} {currency_code} بنجاح", "amounts": lst})
                messages.success(request, f"تمت إضافة الفئة {amt_val} {currency_code} بنجاح.")
            except Exception as e:
                if is_ajax:
                    return JsonResponse({"status": "error", "message": str(e)}, status=400)
                messages.error(request, f"خطأ في إضافة الفئة: {e}")

        elif action == "delete":
            try:
                amt = float(request.POST.get("amount", 0))
                amt_val = int(amt) if amt.is_integer() else amt
                lst = list(current_data.get(currency_code, []))
                if amt_val in lst:
                    lst.remove(amt_val)
                current_data[currency_code] = lst
                settings_obj.quick_deposit_amounts = current_data
                settings_obj.save(update_fields=["quick_deposit_amounts", "updated_at"])
                if is_ajax:
                    return JsonResponse({"status": "ok", "message": f"تم حذف الفئة {amt_val} {currency_code}", "amounts": lst})
                messages.success(request, f"تم حذف الفئة {amt_val} {currency_code} بنجاح.")
            except Exception as e:
                if is_ajax:
                    return JsonResponse({"status": "error", "message": str(e)}, status=400)
                messages.error(request, f"خطأ في حذف الفئة: {e}")

        elif action == "reset":
            current_data[currency_code] = list(KYCSettings.DEFAULT_QUICK_AMOUNTS.get(currency_code, [5, 10, 20, 50, 100, 250, 500]))
            settings_obj.quick_deposit_amounts = current_data
            settings_obj.save(update_fields=["quick_deposit_amounts", "updated_at"])
            if is_ajax:
                return JsonResponse({"status": "ok", "message": "تمت استعادة الفئات الافتراضية", "amounts": current_data[currency_code]})
            messages.success(request, "تمت استعادة الفئات الافتراضية بنجاح.")

        return redirect("control_quick_amounts")

    quick_amounts = settings_obj.get_quick_amounts()
    return render(request, "site/control_quick_amounts.html", {
        "quick_amounts": quick_amounts,
        "currencies": currencies,
        "title": "إدارة فئات التعبئة السريعة"
    })


def api_app_shipping_rates(request):
    """Returns active Syrian governorates, neighborhoods, and server-configured shipping fees."""
    from apps.accounts.models import KYCSettings
    req_store = getattr(request, "store", None)
    _, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)
    rates = KYCSettings.get_settings().get_shipping_rates(syp_rate=syp_buy_rate)
    return JsonResponse({
        "status": "success",
        "syp_rate": syp_buy_rate,
        "governorates": rates,
    })


def control_shipping_settings(request):
    """Admin Control view to configure delivery shipping fees & custom districts per Syrian governorate."""
    from decimal import Decimal
    from apps.accounts.models import KYCSettings
    from apps.orders.syria_shipping import SYRIAN_GOVERNORATES, _clean_areas_list

    if not request.user.is_authenticated or not _is_app_admin(request.user, getattr(request, "store", None)):
        messages.error(request, "غير مصرح لك بالوصول لإعدادات التوصيل.")
        return redirect("control_dashboard")

    settings_obj = KYCSettings.get_settings()
    req_store = getattr(request, "store", None)
    _, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)
    gov_map = {g["code"]: g for g in SYRIAN_GOVERNORATES}

    def _clear_feed_caches():
        try:
            from django.core.cache import cache
            store_key = str(req_store.id) if req_store else "main"
            cache.delete(f"api_app_home_feed_v7_{store_key}")
            cache.delete("api_app_home_feed_v7_main")
        except Exception:
            pass

    if request.method == "POST":
        action = request.POST.get("action", "save_all").strip()
        is_ajax = request.headers.get("x-requested-with") == "XMLHttpRequest" or request.POST.get("is_ajax") == "1"
        existing = dict(settings_obj.governorate_shipping_fees or {})

        def _gov_area_details_for(code_key):
            rates_all = settings_obj.get_shipping_rates(syp_rate=syp_buy_rate)
            for item in rates_all:
                if item.get("code") == code_key:
                    return item.get("area_details", []), item.get("areas", [])
            return [], []

        if action in ("set_area_fee", "edit_area"):
            gov_code = request.POST.get("gov_code", "").strip()
            old_name = request.POST.get("old_area_name", request.POST.get("area_name", "")).strip()
            new_name = request.POST.get("new_area_name", request.POST.get("area_name", "")).strip() or old_name
            pricing_mode = request.POST.get("pricing_mode", "").strip().lower()
            fee_raw = str(request.POST.get("area_fee", "")).strip()
            area_free = request.POST.get("area_free") in ("on", "1", "true") or pricing_mode == "free"
            g_def = gov_map.get(gov_code)
            if not g_def or not old_name or not new_name:
                if is_ajax:
                    return JsonResponse({"status": "error", "message": "بيانات المنطقة غير صالحة"}, status=400)
                return redirect("control_shipping_settings")
            ov = dict(existing.get(gov_code) or {})
            base_areas = ov.get("areas") if isinstance(ov.get("areas"), list) else list(g_def["areas"])
            if old_name != new_name:
                updated_areas = []
                replaced = False
                for a in base_areas:
                    if a == old_name:
                        updated_areas.append(new_name)
                        replaced = True
                    elif a != new_name:
                        updated_areas.append(a)
                if not replaced:
                    updated_areas.append(new_name)
                ov["areas"] = _clean_areas_list(updated_areas)

            area_fees = dict(ov.get("area_fees") or {})
            if old_name != new_name and old_name in area_fees:
                area_fees[new_name] = area_fees.pop(old_name)

            if pricing_mode == "inherit" or (not pricing_mode and not fee_raw and not area_free):
                area_fees.pop(new_name, None)
                msg_text = f"تم حفظ منطقة ({new_name}) وتتبع تسعيرة محافظة {g_def['name']}"
            elif area_free:
                area_fees[new_name] = {"mode": "fixed", "fee_usd": 0.0, "is_free": True}
                msg_text = f"تم تحديد توصيل مجاني ($0) لمنطقة ({new_name})"
            else:
                try:
                    f_val = float(max(Decimal("0.00"), Decimal(fee_raw or "0")).quantize(Decimal("0.01")))
                except Exception:
                    if is_ajax:
                        return JsonResponse({"status": "error", "message": "أدخل مبلغاً صحيحاً بالدولار"}, status=400)
                    messages.error(request, "أدخل مبلغاً صحيحاً بالدولار.")
                    return redirect("control_shipping_settings")
                if pricing_mode == "addon":
                    area_fees[new_name] = {"mode": "addon", "extra_fee_usd": f_val, "fee_usd": f_val, "is_free": False}
                    msg_text = f"تمت إضافة +${f_val:.2f} فوق سعر المحافظة لمنطقة ({new_name})"
                else:
                    area_fees[new_name] = {"mode": "fixed", "fee_usd": f_val, "is_free": f_val == 0.0}
                    msg_text = f"تم تحديد رسوم مستقلة (${f_val:.2f}) لمنطقة ({new_name})"
            ov["area_fees"] = area_fees
            existing[gov_code] = ov
            settings_obj.governorate_shipping_fees = existing
            settings_obj.save(update_fields=["governorate_shipping_fees", "updated_at"])
            _clear_feed_caches()
            details, raw_list = _gov_area_details_for(gov_code)
            if is_ajax:
                return JsonResponse({"status": "ok", "area_details": details, "areas": raw_list, "message": msg_text})
            messages.success(request, msg_text)
            return redirect("control_shipping_settings")

        if action == "add_area":
            gov_code = request.POST.get("gov_code", "").strip()
            area_name = request.POST.get("area_name", "").strip()
            pricing_mode = request.POST.get("pricing_mode", "inherit").strip().lower()
            fee_raw = str(request.POST.get("area_fee", "")).strip()
            g_def = gov_map.get(gov_code)
            if not g_def or not area_name:
                if is_ajax:
                    return JsonResponse({"status": "error", "message": "يرجى إدخال اسم المنطقة بشكل صحيح"}, status=400)
                messages.error(request, "يرجى إدخال اسم المنطقة بشكل صحيح.")
                return redirect("control_shipping_settings")
            ov = dict(existing.get(gov_code) or {})
            base_areas = ov.get("areas") if isinstance(ov.get("areas"), list) else list(g_def["areas"])
            if area_name not in base_areas:
                base_areas.append(area_name)
            ov["areas"] = _clean_areas_list(base_areas)
            if pricing_mode in ("addon", "fixed") and fee_raw:
                try:
                    f_val = float(max(Decimal("0.00"), Decimal(fee_raw)).quantize(Decimal("0.01")))
                    area_fees = dict(ov.get("area_fees") or {})
                    if pricing_mode == "addon":
                        area_fees[area_name] = {"mode": "addon", "extra_fee_usd": f_val, "fee_usd": f_val, "is_free": False}
                    else:
                        area_fees[area_name] = {"mode": "fixed", "fee_usd": f_val, "is_free": f_val == 0.0}
                    ov["area_fees"] = area_fees
                except Exception:
                    pass
            elif pricing_mode == "free":
                area_fees = dict(ov.get("area_fees") or {})
                area_fees[area_name] = {"mode": "fixed", "fee_usd": 0.0, "is_free": True}
                ov["area_fees"] = area_fees
            existing[gov_code] = ov
            settings_obj.governorate_shipping_fees = existing
            settings_obj.save(update_fields=["governorate_shipping_fees", "updated_at"])
            _clear_feed_caches()
            details, raw_list = _gov_area_details_for(gov_code)
            if is_ajax:
                return JsonResponse({"status": "ok", "area_details": details, "areas": raw_list, "message": f"تمت إضافة منطقة ({area_name}) إلى {g_def['name']}"})
            messages.success(request, f"تمت إضافة منطقة ({area_name}) إلى {g_def['name']} بنجاح.")
            return redirect("control_shipping_settings")

        if action == "delete_area":
            gov_code = request.POST.get("gov_code", "").strip()
            area_name = request.POST.get("area_name", "").strip()
            g_def = gov_map.get(gov_code)
            if not g_def or not area_name:
                if is_ajax:
                    return JsonResponse({"status": "error", "message": "بيانات المنطقة غير صالحة"}, status=400)
                return redirect("control_shipping_settings")
            ov = dict(existing.get(gov_code) or {})
            base_areas = ov.get("areas") if isinstance(ov.get("areas"), list) else list(g_def["areas"])
            ov["areas"] = [a for a in _clean_areas_list(base_areas) if a != area_name]
            area_fees = dict(ov.get("area_fees") or {})
            area_fees.pop(area_name, None)
            if area_fees:
                ov["area_fees"] = area_fees
            else:
                ov.pop("area_fees", None)
            existing[gov_code] = ov
            settings_obj.governorate_shipping_fees = existing
            settings_obj.save(update_fields=["governorate_shipping_fees", "updated_at"])
            _clear_feed_caches()
            details, raw_list = _gov_area_details_for(gov_code)
            if is_ajax:
                return JsonResponse({"status": "ok", "area_details": details, "areas": raw_list, "message": f"تم حذف منطقة ({area_name})"})
            messages.success(request, f"تم حذف منطقة ({area_name}) من {g_def['name']}.")
            return redirect("control_shipping_settings")

        if action == "reset_areas":
            gov_code = request.POST.get("gov_code", "").strip()
            g_def = gov_map.get(gov_code)
            if g_def:
                ov = dict(existing.get(gov_code) or {})
                ov.pop("areas", None)
                ov.pop("area_fees", None)
                existing[gov_code] = ov
                settings_obj.governorate_shipping_fees = existing
                settings_obj.save(update_fields=["governorate_shipping_fees", "updated_at"])
                _clear_feed_caches()
                details, raw_list = _gov_area_details_for(gov_code)
                if is_ajax:
                    return JsonResponse({"status": "ok", "area_details": details, "areas": raw_list, "message": f"تمت استعادة المناطق الافتراضية لمحافظة {g_def['name']}"})
                messages.success(request, f"تمت استعادة مناطق {g_def['name']} الافتراضية.")
            return redirect("control_shipping_settings")

        if action == "reset":
            settings_obj.governorate_shipping_fees = {}
            settings_obj.save(update_fields=["governorate_shipping_fees", "updated_at"])
            _clear_feed_caches()
            messages.success(request, "تمت استعادة رسوم التوصيل والمناطق الافتراضية لجميع المحافظات السورية بنجاح (حلب مجاني بنفس اليوم).")
            return redirect("control_shipping_settings")

        new_overrides = {}
        for g in SYRIAN_GOVERNORATES:
            code = g["code"]
            prev_ov = existing.get(code) if isinstance(existing.get(code), dict) else {}
            fee_raw = str(request.POST.get(f"fee_{code}", g["default_fee_usd"])).strip()
            try:
                fee_dec = max(Decimal("0.00"), Decimal(fee_raw or "0")).quantize(Decimal("0.01"))
                fee_val = float(fee_dec)
            except Exception:
                fee_val = float(g["default_fee_usd"])
            is_free = request.POST.get(f"free_{code}") in ("on", "1", "true") or fee_val == 0.0
            enabled = request.POST.get(f"enabled_{code}") in ("on", "1", "true")
            eta = str(request.POST.get(f"eta_{code}", g["default_eta"])).strip() or g["default_eta"]
            item_ov = {
                "fee_usd": 0.0 if is_free else fee_val,
                "is_free": is_free,
                "enabled": enabled,
                "eta": eta,
            }
            if isinstance(prev_ov.get("areas"), list):
                item_ov["areas"] = prev_ov["areas"]
            if isinstance(prev_ov.get("area_fees"), dict):
                item_ov["area_fees"] = prev_ov["area_fees"]
            new_overrides[code] = item_ov
        settings_obj.governorate_shipping_fees = new_overrides
        settings_obj.save(update_fields=["governorate_shipping_fees", "updated_at"])
        _clear_feed_caches()
        messages.success(request, "تم حفظ رسوم الشحن والمناطق ومدد التوصيل للمحافظات السورية بنجاح وتمت مزامنتها مع التطبيق.")
        return redirect("control_shipping_settings")

    governorates = settings_obj.get_shipping_rates(syp_rate=syp_buy_rate)
    return render(request, "site/control_shipping_settings.html", {
        "governorates": governorates,
        "syp_rate": syp_buy_rate,
        "title": "إعدادات التوصيل والمحافظات السورية",
    })


def payment_status_view(request):
    """
    Renders the interactive payment result/status page for deposits and orders.
    Can be loaded directly or redirected to after payment gateway callbacks.
    """
    from apps.payments.models import DepositRequest
    from apps.orders.models import Order
    from apps.wallets.services import get_or_create_wallet
    from django.urls import reverse

    target_type = request.GET.get("type", "")
    obj_id = request.GET.get("id") or request.GET.get("deposit_id") or request.GET.get("order_id") or ""
    bill_param = request.GET.get("bill_no") or request.GET.get("billNo") or ""
    status_param = request.GET.get("status", "").lower()
    req_action = (request.POST.get("action") or request.GET.get("action") or "").lower()
    user_wants_cancel = (
        req_action in ("cancel", "cancelled", "canceled", "user_cancel")
        or status_param in ("cancel", "cancelled", "canceled", "user_cancel")
        or request.GET.get("cancel") in ("1", "true", "yes")
    )

    # Auto-detect target_type if not provided
    if not target_type:
        if bill_param.startswith("ORD-") or request.GET.get("order_id"):
            target_type = "order"
        elif bill_param.startswith("DEP-") or request.GET.get("deposit_id"):
            target_type = "deposit"
        elif obj_id:
            from apps.orders.models import Order
            from apps.common.tenant_utils import bypass_tenant_filter
            with bypass_tenant_filter():
                if Order.all_objects.filter(pk=obj_id).exists():
                    target_type = "order"
                else:
                    target_type = "deposit"
        else:
            target_type = "deposit" 
    
    status = "pending"
    title = "حالة عملية الدفع"
    message = ""
    amount_display = ""
    secondary_amount_display = ""
    provider_title = "بوابة دفع إلكترونية"
    provider_logo = None
    reference = ""
    tran_id = ""
    redirect_url = reverse("dashboard_wallet")
    wallet_balance = None
    debt_balance = None
    customer_name = ""
    customer_phone = ""
    shipping_address = ""
    shipping_map_url = ""
    invoice_url = ""

    def _resolve_gateway_branding(provider_code="", store_obj=None, pm_obj=None):
        """Fetch real gateway name and logo from the site's PaymentGatewayIntegration / PaymentMethod models."""
        from apps.payments.models import PaymentGatewayIntegration, PaymentMethod
        from apps.common.tenant_utils import bypass_tenant_filter
        resolved_title = ""
        resolved_logo = None
        norm_code = (provider_code or "").lower().strip()
        if norm_code in ("shamcash", "sham_cash"):
            norm_code = "sham_cash"
        elif norm_code in ("direct_paymera", "paymera"):
            norm_code = "paymera"
        elif norm_code in ("direct_mtn_pay", "mtn_pay", "mtn"):
            norm_code = "mtn_pay"
        elif norm_code in ("direct_syriatel_cash", "syriatel_cash", "syriatel"):
            norm_code = "syriatel_cash"

        with bypass_tenant_filter():
            if pm_obj:
                if pm_obj.logo and getattr(pm_obj.logo, "name", "") and "shamcash.svg" not in pm_obj.logo.name:
                    try:
                        resolved_logo = pm_obj.logo.url
                    except Exception:
                        pass
                if getattr(pm_obj, "gateway", None):
                    gw = pm_obj.gateway
                    if not resolved_logo and gw.logo and getattr(gw.logo, "name", "") and "shamcash.svg" not in gw.logo.name:
                        try:
                            resolved_logo = gw.logo.url
                        except Exception:
                            pass
                    if not resolved_logo:
                        resolved_logo = gw.logo_url
                    resolved_title = (gw.name if gw.name and not any(ch in gw.name for ch in ['\ufffd', '?']) else "") or gw.get_provider_display()
                if not resolved_logo:
                    resolved_logo = pm_obj.logo_url
                if not resolved_title:
                    resolved_title = pm_obj.name

            if norm_code and (not resolved_logo or not resolved_title):
                gw_qs = list(PaymentGatewayIntegration.all_objects.filter(provider=norm_code).order_by("-is_active", "-id"))
                if store_obj:
                    gw_qs.sort(key=lambda g: 0 if g.store_id == store_obj.id else 1)
                for gw in gw_qs:
                    if not resolved_title:
                        resolved_title = (gw.name if gw.name and not any(ch in gw.name for ch in ['\ufffd', '?']) else "") or gw.get_provider_display()
                    if not resolved_logo and gw.logo and getattr(gw.logo, "name", "") and "shamcash.svg" not in gw.logo.name:
                        try:
                            resolved_logo = gw.logo.url
                        except Exception:
                            pass
                    if not resolved_logo and gw.logo_url:
                        resolved_logo = gw.logo_url
                    if not resolved_logo:
                        linked_pm = PaymentMethod.all_objects.filter(gateway=gw).first()
                        if linked_pm and linked_pm.logo_url:
                            resolved_logo = linked_pm.logo_url
                    if resolved_logo and resolved_title:
                        break

            if not resolved_logo and norm_code:
                kw = "شام" if norm_code == "sham_cash" else ("بيميرا" if norm_code == "paymera" else norm_code)
                for m in PaymentMethod.all_objects.filter(name__icontains=kw).order_by("-is_active", "-id"):
                    if m.logo and getattr(m.logo, "name", "") and "shamcash.svg" not in m.logo.name:
                        try:
                            resolved_logo = m.logo.url
                            break
                        except Exception:
                            pass
                    if m.logo_url:
                        resolved_logo = m.logo_url
                        break

        if not resolved_title:
            if norm_code == "sham_cash":
                resolved_title = "شام كاش (ShamCash)"
            elif norm_code == "paymera":
                resolved_title = "بيميرا (Paymera)"
            elif norm_code == "mtn_pay":
                resolved_title = "Cash Mobile"
            elif norm_code == "syriatel_cash":
                resolved_title = "سيريتل كاش (Syriatel Cash)"
            else:
                resolved_title = "بوابة دفع إلكترونية"
        return resolved_title, resolved_logo

    if request.user.is_authenticated:
        try:
            wallet = get_or_create_wallet(request.user)
            wallet_balance = f"{wallet.available_balance:,.2f} {wallet.currency.code}"
            if wallet.debt_balance > 0:
                debt_balance = f"-{wallet.debt_balance:,.2f} {wallet.currency.code}"
        except Exception:
            pass

    if target_type == "deposit":
        redirect_url = reverse("dashboard_wallet")
        deposit = None
        if obj_id:
            from apps.common.tenant_utils import bypass_tenant_filter
            with bypass_tenant_filter():
                deposit = DepositRequest.all_objects.filter(pk=obj_id).first()
        if deposit:
            # Handle user explicit cancellation
            if user_wants_cancel and deposit.status == DepositRequest.Status.PENDING:
                deposit.status = DepositRequest.Status.REJECTED
                deposit.admin_note = "تم إلغاء عملية الدفع من قبل المستخدم."
                deposit.save(update_fields=["status", "admin_note", "updated_at"])
                deposit.refresh_from_db()

            # Active realtime verification with ShamCash if still pending or rejected before payment propagated
            if deposit.status in (DepositRequest.Status.PENDING, DepositRequest.Status.REJECTED) and not user_wants_cancel and deposit.payment_method and getattr(deposit.payment_method, "gateway", None):
                gw = deposit.payment_method.gateway
                if getattr(gw, "provider", "") == "sham_cash":
                    try:
                        from apps.payments.views_shamcash import reconcile_shamcash_deposit_if_overdue
                        reconcile_shamcash_deposit_if_overdue(deposit, force=False)
                        deposit.refresh_from_db()
                    except Exception as err:
                        import logging
                        logging.getLogger(__name__).warning(f"Could not reconcile ShamCash deposit in payment_status_view: {err}")
                elif getattr(gw, "provider", "") == "mtn_pay":
                    try:
                        from apps.payments.gateways import gateway_for
                        gw_inst = gateway_for(gw)
                        gw_inst.verify_payment(deposit)
                        deposit.refresh_from_db()
                    except Exception as err:
                        import logging
                        logging.getLogger(__name__).warning(f"Could not actively check MTNPay deposit in payment_status_view: {err}")
                elif getattr(gw, "provider", "") == "syriatel_cash":
                    try:
                        from apps.payments.gateways import gateway_for
                        gw_inst = gateway_for(gw)
                        gw_inst.verify_payment(deposit)
                        deposit.refresh_from_db()
                    except Exception as err:
                        import logging
                        logging.getLogger(__name__).warning(f"Could not actively check Syriatel Cash deposit in payment_status_view: {err}")

            reference = deposit.gateway_payment_id or str(deposit.id)[:8]
            tran_id = deposit.transaction_id or ""
            dep_curr = deposit.currency.code if deposit.currency else "USD"
            amount_display = f"{deposit.amount:,.2f} {dep_curr}"
            if deposit.user:
                customer_name = deposit.user.get_full_name() or deposit.user.username or deposit.user.email or ""
                customer_phone = getattr(deposit.user, "phone", "") or ""

            gw_provider_code = getattr(deposit.payment_method.gateway, "provider", "") if (deposit.payment_method and getattr(deposit.payment_method, "gateway", None)) else ""
            provider_title, provider_logo = _resolve_gateway_branding(
                provider_code=gw_provider_code,
                store_obj=getattr(deposit, "store", None),
                pm_obj=deposit.payment_method,
            )

            if deposit.currency and deposit.currency.code == "USD" and deposit.metadata and deposit.metadata.get("syp_amount"):
                secondary_amount_display = f"{deposit.metadata['syp_amount']:,} SYP"

            if deposit.status == DepositRequest.Status.COMPLETED or status_param in ("success", "completed", "paid"):
                status = "success"
                title = "تم شحن الرصيد بنجاح!"
                message = f"تم تأكيد عملية الدفع بنجاح عبر {provider_title} وتم شحن رصيد محفظتك فورياً."
            elif deposit.status == DepositRequest.Status.REJECTED or status_param in ("failed", "rejected", "cancel", "canceled", "cancelled") or user_wants_cancel:
                is_cancelled_by_user = user_wants_cancel or ("المستخدم" in (deposit.admin_note or "")) or status_param in ("cancel", "canceled", "cancelled")
                if is_cancelled_by_user:
                    status = "cancelled"
                    title = "تم إلغاء عملية الدفع"
                    message = "تم إلغاء عملية الدفع من قبل المستخدم، ولم يتم خصم أي رصيد من حسابك."
                else:
                    status = "failed"
                    title = "فشلت عملية الدفع"
                    message = deposit.admin_note or "تعذر تأكيد عملية الدفع من قبل المزود."
            else:
                status = "pending"
                title = "العملية قيد المراجعة والمعالجة"
                message = "تم تسجيل طلبك وجارٍ معالجة وتأكيد إشعار السداد مع المزود."

    elif target_type == "order":
        from apps.orders.models import Order, OrderLog
        order = None
        if obj_id:
            from apps.common.tenant_utils import bypass_tenant_filter
            with bypass_tenant_filter():
                order = Order.all_objects.filter(pk=obj_id).first()
        if not order and bill_param:
            from apps.common.tenant_utils import bypass_tenant_filter
            with bypass_tenant_filter():
                from apps.payments.models import ShamCashBillRecord
                rec = ShamCashBillRecord.objects.filter(bill_no=bill_param).first()
                if rec and rec.order:
                    order = rec.order
                if not order and bill_param.startswith("ORD-"):
                    parts = bill_param.split("-")
                    if len(parts) >= 2:
                        order = Order.all_objects.filter(number=parts[1]).first()
                if not order:
                    order = Order.all_objects.filter(metadata__gateway_payment_id=bill_param).first()
        if order:
            # Handle user explicit cancellation
            if user_wants_cancel and order.status == Order.Status.PENDING:
                from apps.common.tenant_utils import bypass_tenant_filter
                with bypass_tenant_filter():
                    order.status = Order.Status.CANCELLED
                    order.admin_note = "تم إلغاء عملية الدفع من قبل المستخدم."
                    order.save(update_fields=["status", "admin_note", "updated_at"])
                    OrderLog.objects.create(
                        order=order,
                        status=Order.Status.CANCELLED,
                        note="تم إلغاء عملية الدفع والطلب من قبل المستخدم.",
                        created_by=request.user if request.user.is_authenticated else None,
                    )
                    order.refresh_from_db()

            # Active realtime verification with ShamCash or Paymera if still pending or previously marked cancelled before payment propagated
            if order.status in (Order.Status.PENDING, Order.Status.PROCESSING, Order.Status.CANCELLED) and not user_wants_cancel:
                order_provider = (order.metadata.get("payment_provider") or order.metadata.get("payment_gateway") or "") if isinstance(order.metadata, dict) else ""
                active_bill = (
                    (order.metadata.get("gateway_payment_id") if order.metadata else "")
                    or (order.metadata.get("shamcash_bill_no") if order.metadata else "")
                    or bill_param
                    or ""
                )
                if not active_bill and order_provider != "paymera":
                    from apps.payments.models import ShamCashBillRecord
                    record = ShamCashBillRecord.objects.filter(order=order).order_by("-created_at").first()
                    if record:
                        active_bill = record.bill_no

                if active_bill and order_provider == "paymera":
                    try:
                        from apps.payments.models import PaymentGatewayIntegration
                        from apps.payments.paymera import PaymeraClient
                        from apps.orders.services import finalize_paid_gateway_order
                        from apps.common.tenant_utils import bypass_tenant_filter
                        with bypass_tenant_filter():
                            pm_gw = PaymentGatewayIntegration.all_objects.filter(
                                provider=PaymentGatewayIntegration.Provider.PAYMERA,
                                is_active=True
                            ).first()
                        if pm_gw:
                            pm_client = PaymeraClient.from_integration(pm_gw)
                            status_res = pm_client.get_payment_status(active_bill)
                            pm_st = status_res.get("status")
                            if pm_st == PaymeraClient.STATUS_ACCEPTED:
                                if order.status == Order.Status.CANCELLED:
                                    with bypass_tenant_filter():
                                        order.status = Order.Status.PENDING
                                        order.admin_note = "تم تأكيد السداد من بيميرا وتفعيل الطلب."
                                        order.save(update_fields=["status", "admin_note", "updated_at"])
                                finalize_paid_gateway_order(order, status_res)
                                order.refresh_from_db()
                            elif pm_st in (PaymeraClient.STATUS_CANCELED, PaymeraClient.STATUS_FAILED) and order.status == Order.Status.PENDING:
                                with bypass_tenant_filter():
                                    order.status = Order.Status.CANCELLED
                                    order.admin_note = "تم إلغاء عملية الدفع من قبل المستخدم." if pm_st == PaymeraClient.STATUS_CANCELED else f"Paymera status: {pm_st}"
                                    order.save(update_fields=["status", "admin_note", "updated_at"])
                                    order.refresh_from_db()
                    except Exception as err:
                        import logging
                        logging.getLogger(__name__).warning(f"Could not actively check Paymera order in payment_status_view: {err}")

                elif active_bill and order_provider in ("mtn_pay", "mtn"):
                    try:
                        from apps.payments.gateways import gateway_for
                        gw_inst = gateway_for("mtn_pay")
                        gw_inst.verify_order_payment(order)
                        order.refresh_from_db()
                    except Exception as err:
                        import logging
                        logging.getLogger(__name__).warning(f"Could not actively check MTNPay order in payment_status_view: {err}")

                elif active_bill and order_provider in ("syriatel_cash", "syriatel"):
                    try:
                        from apps.payments.gateways import gateway_for
                        gw_inst = gateway_for("syriatel_cash")
                        gw_inst.verify_order_payment(order)
                        order.refresh_from_db()
                    except Exception as err:
                        import logging
                        logging.getLogger(__name__).warning(f"Could not actively check Syriatel Cash order in payment_status_view: {err}")

                elif active_bill:
                    try:
                        from apps.payments.views_shamcash import reconcile_shamcash_order_if_overdue
                        reconcile_shamcash_order_if_overdue(order, force=False)
                        order.refresh_from_db()
                    except Exception as err:
                        import logging
                        logging.getLogger(__name__).warning(f"Could not reconcile ShamCash order in payment_status_view: {err}")

            redirect_url = reverse("dashboard_order_detail", kwargs={"pk": order.id})
            invoice_url = reverse("dashboard_order_invoice", kwargs={"pk": order.id})
            reference = str(getattr(order, "number", None) or getattr(order, "order_number", None) or order.id)[:12]
            order_total = getattr(order, "total_price", None) or getattr(order, "total_amount", None) or Decimal("0.00")
            
            # Format order amounts and provider info
            order_meta = order.metadata if isinstance(order.metadata, dict) else {}
            tran_id = str(order_meta.get("shamcash_tran_id") or order_meta.get("gateway_payment_id") or "")
            customer_name = getattr(order, "shipping_name", "") or order_meta.get("shipping_name") or (getattr(order.customer, "display_name", "") or order.customer.get_full_name() or order.customer.username or order.customer.email if order.customer else "عميل المتجر")
            customer_phone = getattr(order, "shipping_phone", "") or order_meta.get("shipping_phone") or (getattr(order.customer, "phone", "") or getattr(order.customer, "phone_number", "") if order.customer else "")
            shipping_address = getattr(order, "shipping_address", "") or order_meta.get("shipping_address") or ""
            shipping_map_url = order_meta.get("shipping_map_url") or ""

            charge_curr = order_meta.get("gateway_charge_currency") or order_meta.get("gateway_currency") or "USD"
            charge_amt_str = order_meta.get("gateway_charge_amount")
            
            amount_display = f"${order_total:,.2f} USD"
            secondary_amount_display = ""
            if charge_curr == "SYP" and charge_amt_str:
                try:
                    syp_num = Decimal(str(charge_amt_str))
                    secondary_amount_display = f"{syp_num:,.0f} ل.س (شام كاش)"
                except Exception:
                    pass

            detected_provider = order_meta.get("payment_provider") or ("sham_cash" if "ORD-" in bill_param else "")
            provider_title, provider_logo = _resolve_gateway_branding(
                provider_code=detected_provider,
                store_obj=getattr(order, "store", None),
                pm_obj=None,
            )

            order_items = []
            for item in order.items.select_related("variant", "variant__product").all():
                p_name = item.variant.product.name if (item.variant and item.variant.product) else "منتج"
                v_name = item.variant.name if item.variant else ""
                order_items.append({
                    "product_name": p_name,
                    "variant_name": v_name,
                    "quantity": item.quantity,
                    "unit_price": f"${item.unit_price:,.2f}",
                    "total_price": f"${(item.unit_price * item.quantity):,.2f}",
                })
            if order.status in (Order.Status.PROCESSING, Order.Status.COMPLETED) or status_param in ("success", "paid"):
                status = "success"
                title = "تم تأكيد طلبك وسداد قيمته بنجاح!"
                message = "تم تأكيد عملية الدفع بنجاح وجارٍ تنفيذ وتجهيز طلبك فورياً."
            elif order.status == Order.Status.CANCELLED or status_param in ("failed", "cancelled", "cancel", "canceled") or user_wants_cancel:
                is_cancelled_by_user = user_wants_cancel or ("المستخدم" in (order.admin_note or "")) or status_param in ("cancel", "canceled", "cancelled")
                if is_cancelled_by_user:
                    status = "cancelled"
                    title = "تم إلغاء الطلب"
                    message = "تم إلغاء عملية الدفع والطلب من قبل المستخدم، ولم يتم خصم أي رصيد من حسابك."
                else:
                    status = "failed"
                    title = "فشل سداد الطلب"
                    message = order.admin_note or "لم تكتمل عملية السداد."
            else:
                status = "pending"
                title = "طلبك قيد المتابعة"
                message = "تم تسجيل الطلب وبانتظار اكتمال التحقق من السداد."

    # Refresh wallet balance if authenticated
    if request.user.is_authenticated:
        try:
            wallet = get_or_create_wallet(request.user)
            wallet_balance = f"{wallet.available_balance:,.2f} {wallet.currency.code}"
            if wallet.debt_balance > 0:
                debt_balance = f"-{wallet.debt_balance:,.2f} {wallet.currency.code}"
            else:
                debt_balance = None
        except Exception:
            pass

    ctx = {
        "status": status,
        "title": title,
        "message": message,
        "amount_display": amount_display,
        "secondary_amount_display": secondary_amount_display,
        "provider_title": provider_title,
        "provider_logo": provider_logo,
        "reference": reference,
        "tran_id": tran_id,
        "redirect_url": redirect_url,
        "invoice_url": invoice_url,
        "wallet_balance": wallet_balance,
        "debt_balance": debt_balance,
        "target_type": target_type,
        "timestamp": timezone.now().strftime("%Y-%m-%d %H:%M"),
        "auto_redirect": (status == "success"),
        "order_items": order_items if target_type == "order" else [],
        "customer_name": customer_name,
        "customer_phone": customer_phone,
        "shipping_address": shipping_address,
        "shipping_map_url": shipping_map_url,
    }

    # AJAX / Polling JSON response
    if request.headers.get("x-requested-with") == "XMLHttpRequest" or request.GET.get("format") == "json" or request.GET.get("poll") == "1":
        return JsonResponse(ctx)

    return render(request, "site/payment_status.html", ctx)
