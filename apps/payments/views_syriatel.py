import json
import logging
import os
from decimal import Decimal

import requests
from django.contrib import messages
from django.contrib.auth.decorators import login_required
from django.http import Http404, JsonResponse
from django.shortcuts import get_object_or_404, redirect, render
from django.utils import timezone
from django.views.decorators.http import require_POST

from apps.payments.models import (
    DepositRequest,
    PaymentGatewayIntegration,
    SyriatelCashApiLog,
    SyriatelCashConfig,
    SyriatelCashTransaction,
)
from apps.payments.syriatel_cash import (
    SYRIATEL_GSM_LOCAL_PREFIXES,
    SYRIATEL_OTP_VALIDITY_SECONDS,
    SyriatelCashClient,
    SyriatelCashError,
    normalize_digits,
)

logger = logging.getLogger(__name__)


def _is_staff_or_admin(user) -> bool:
    if not user or not user.is_authenticated:
        return False
    return bool(
        user.is_superuser
        or user.is_staff
        or getattr(user, "role", "") in ("super_admin", "admin", "support")
    )


def _get_or_create_default_syriatel_config(store=None) -> SyriatelCashConfig:
    client = SyriatelCashClient.from_integration(store=store)
    return client.config


def _ensure_syriatel_tx_access(request, tx: SyriatelCashTransaction) -> None:
    if (tx.order_id or tx.deposit_id) and tx.user_id and tx.user_id != request.user.id and not _is_staff_or_admin(request.user):
        raise Http404("العملية غير موجودة")


def _expire_syriatel_tx_if_needed(tx: SyriatelCashTransaction) -> tuple[bool, int]:
    """
    Enforces the 10-minute OTP & transaction timeout:
    - Once `first_request_sent_at` is set, the OTP validity period is strictly 10 minutes (600s).
    - Before `first_request_sent_at`, uses `tx.ttl_seconds` (10 min for orders/deposits, custom for standalone links).
    """
    if tx.status == SyriatelCashTransaction.Status.PAID:
        return False, 0
    if tx.status == SyriatelCashTransaction.Status.FAILED:
        return False, 0
    if tx.status == SyriatelCashTransaction.Status.CANCELLED:
        return True, 0
    if tx.status == SyriatelCashTransaction.Status.EXPIRED:
        return True, 0

    now = timezone.now()
    if tx.otp_expires_at:
        remaining = max(0, int((tx.otp_expires_at - now).total_seconds()))
    elif tx.first_request_sent_at:
        exp = tx.first_request_sent_at + timezone.timedelta(seconds=SYRIATEL_OTP_VALIDITY_SECONDS)
        remaining = max(0, int((exp - now).total_seconds()))
    else:
        ttl_sec = min(int(tx.ttl_seconds or 600), 600) if (tx.order_id or tx.deposit_id) else int(tx.ttl_seconds or 900)
        elapsed = int((now - tx.created_at).total_seconds())
        remaining = max(0, ttl_sec - elapsed)

    if remaining > 0:
        return False, remaining

    # Do not expire if an uncertain delivery retry is still inside its 10-min OTP window
    if tx.delivery_uncertain and tx.first_request_sent_at:
        if now <= tx.first_request_sent_at + timezone.timedelta(seconds=SYRIATEL_OTP_VALIDITY_SECONDS):
            return False, 15

    tx.status = SyriatelCashTransaction.Status.EXPIRED
    tx.delivery_uncertain = False
    tx.pending_retry_method = ""
    tx.pending_retry_params = {}
    tx.next_retry_at = None
    tx.save(
        update_fields=[
            "status",
            "delivery_uncertain",
            "pending_retry_method",
            "pending_retry_params",
            "next_retry_at",
            "updated_at",
        ]
    )

    if tx.order_id:
        try:
            ord_obj = tx.order
            if ord_obj and getattr(ord_obj, "status", "") in ("pending", "awaiting_payment", "unpaid"):
                ord_obj.status = "cancelled"
                ord_obj.save(update_fields=["status"])
        except Exception:
            pass

    if tx.deposit_id:
        try:
            dep_obj = tx.deposit
            if dep_obj and dep_obj.status in (DepositRequest.Status.PENDING, DepositRequest.Status.UNDER_REVIEW):
                dep_obj.status = DepositRequest.Status.REJECTED
                dep_obj.admin_note = (dep_obj.admin_note or "") + "\n[إغلاق تلقائي]: انتهت مهلة الدفع عبر سيريتل كاش (10 دقائق) دون إتمام السداد."
                dep_obj.save(update_fields=["status", "admin_note", "updated_at"])
        except Exception:
            pass

    return True, 0


def _build_syriatel_redirect_urls(tx: SyriatelCashTransaction) -> tuple[str, str]:
    from django.urls import reverse

    if tx.order_id:
        success_url = f"{reverse('payment_status')}?type=order&id={tx.order_id}&status=paid"
        cancel_url = f"{reverse('payment_status')}?type=order&id={tx.order_id}&action=cancel"
    elif tx.deposit_id:
        success_url = f"{reverse('payment_status')}?type=deposit&id={tx.deposit_id}&status=paid"
        cancel_url = f"{reverse('payment_status')}?type=deposit&id={tx.deposit_id}&action=cancel"
    else:
        success_url = "/"
        cancel_url = "/"
    return success_url, cancel_url


def get_saved_syriatel_phones_for_user(user) -> list[str]:
    if not user or not getattr(user, "is_authenticated", False):
        return []
    try:
        prev_phones = (
            SyriatelCashTransaction.objects.filter(user=user)
            .exclude(customer_msisdn="")
            .order_by("-updated_at")
            .values_list("customer_msisdn", flat=True)[:20]
        )
        seen = set()
        out = []
        for raw_p in prev_phones:
            digits = normalize_digits(raw_p)
            if digits.startswith("963") and len(digits) == 12:
                local10 = "0" + digits[3:]
            elif digits.startswith("00963") and len(digits) == 14:
                local10 = "0" + digits[5:]
            else:
                local10 = digits
            if len(local10) == 10 and local10.startswith(SYRIATEL_GSM_LOCAL_PREFIXES) and local10 not in seen:
                seen.add(local10)
                out.append(local10)
                if len(out) >= 3:
                    break
        return out
    except Exception:
        return []


# ══════════════════════════════════════════════════════════════════════════════
# CUSTOMER CHECKOUT & OTP AJAX ENDPOINTS
# ══════════════════════════════════════════════════════════════════════════════

@login_required
def syriatel_checkout_view(request, transaction_id: str):
    """
    Renders the interactive customer-facing Raqamiyat × Syriatel Cash payment page:
    - Step 1: Enter 10-digit Syriatel phone (`093`, `098`, `099`) -> calls `paymentRequest`.
    - Step 2: Enter SMS `OTP` -> calls `paymentConfirmation`, or click Resend OTP -> calls `resendOTP`.
    """
    tx = get_object_or_404(SyriatelCashTransaction, transaction_id=str(transaction_id))
    _ensure_syriatel_tx_access(request, tx)
    is_expired, remaining_seconds = _expire_syriatel_tx_if_needed(tx)
    success_redirect_url, cancel_redirect_url = _build_syriatel_redirect_urls(tx)

    item_summary = ""
    usd_amount = None
    try:
        from apps.common.models import Currency

        active_curr_code = "USD"
        pref_cid = request.session.get("preferred_currency_id")
        if pref_cid:
            pref_curr = Currency.all_objects.filter(id=pref_cid).first()
            if pref_curr and pref_curr.code:
                active_curr_code = pref_curr.code.upper()

        if tx.order:
            names = []
            for item in tx.order.items.select_related("variant", "variant__product").all()[:4]:
                v_obj = item.variant
                p_obj = v_obj.product if v_obj else None
                p_name = p_obj.name if p_obj else ""
                v_name = v_obj.name if v_obj else ""
                label = f"{p_name} ({v_name})" if (p_name and v_name and v_name != p_name) else (p_name or v_name)
                if label:
                    if item.quantity and item.quantity > 1:
                        label = f"{label} × {item.quantity}"
                    names.append(label)
            item_summary = "، ".join(names) or f"طلب شراء #{tx.order.number}"
            meta = tx.order.metadata if isinstance(tx.order.metadata, dict) else {}
            order_disp_curr = str(meta.get("display_currency") or active_curr_code).upper()
            if order_disp_curr == "USD":
                raw_usd = meta.get("base_usd_amount") or tx.order.total_amount
                if raw_usd:
                    usd_amount = f"{Decimal(str(raw_usd)):,.2f}"
        elif tx.deposit:
            item_summary = "شحن رصيد محفظة رقميات"
            dep_curr = tx.deposit.currency.code.upper() if tx.deposit.currency else active_curr_code
            if dep_curr == "USD" and active_curr_code == "USD":
                usd_amount = f"{Decimal(str(tx.deposit.amount)):,.2f}"
    except Exception:
        pass

    saved_syriatel_phones = get_saved_syriatel_phones_for_user(request.user)

    display_phone = tx.customer_msisdn or ""
    if display_phone.startswith("963") and len(display_phone) == 12:
        display_phone = "0" + display_phone[3:]
    elif display_phone.startswith("00963") and len(display_phone) == 14:
        display_phone = "0" + display_phone[5:]

    return render(
        request,
        "payments/syriatel/checkout.html",
        {
            "tx": tx,
            "config": tx.config,
            "item_summary": item_summary or "دفع فاتورة رقميات",
            "usd_amount": usd_amount,
            "display_phone": display_phone,
            "saved_syriatel_phones": saved_syriatel_phones,
            "is_expired": is_expired,
            "remaining_seconds": remaining_seconds,
            "success_redirect_url": success_redirect_url,
            "cancel_redirect_url": cancel_redirect_url,
        },
    )


@login_required
@require_POST
def syriatel_payment_request_ajax(request, transaction_id: str):
    """
    AJAX endpoint for Syriatel Cash Step 2 (`paymentRequest`).
    """
    tx = get_object_or_404(SyriatelCashTransaction, transaction_id=str(transaction_id))
    _ensure_syriatel_tx_access(request, tx)
    is_expired, _ = _expire_syriatel_tx_if_needed(tx)
    if is_expired:
        _, cancel_url = _build_syriatel_redirect_urls(tx)
        return JsonResponse({
            "status": "error",
            "expired": True,
            "redirect_url": cancel_url,
            "message": "انتهت مهلة الدفع لهذه العملية وتم إغلاقها تلقائياً.",
        }, status=400)

    phone = (request.POST.get("phone") or request.POST.get("customerMSISDN") or "").strip()
    if not phone and request.body:
        try:
            body_json = json.loads(request.body.decode("utf-8"))
            phone = str(body_json.get("phone") or body_json.get("customerMSISDN") or "").strip()
        except Exception:
            pass

    client = SyriatelCashClient(tx.config)
    try:
        client.payment_request(tx, customer_msisdn=phone)
        tx.refresh_from_db()
        _, rem_sec = _expire_syriatel_tx_if_needed(tx)
        return JsonResponse({
            "status": "ok",
            "message": "تم إرسال رمز التحقق برسالة نصية إلى رقم هاتفك.",
            "transaction_id": tx.transaction_id,
            "customer_msisdn": tx.customer_msisdn,
            "remaining_seconds": rem_sec,
            "tx_status": tx.status,
        })
    except SyriatelCashError as exc:
        tx.refresh_from_db()
        return JsonResponse({
            "status": "error",
            "delivery_uncertain": tx.delivery_uncertain,
            "transaction_id": tx.transaction_id,
            "message": str(exc),
        }, status=400)


@login_required
@require_POST
def syriatel_payment_confirm_ajax(request, transaction_id: str):
    """
    AJAX endpoint for Syriatel Cash Step 3 (`paymentConfirmation`).
    """
    tx = get_object_or_404(SyriatelCashTransaction, transaction_id=str(transaction_id))
    _ensure_syriatel_tx_access(request, tx)
    is_expired, _ = _expire_syriatel_tx_if_needed(tx)
    if is_expired:
        _, cancel_url = _build_syriatel_redirect_urls(tx)
        return JsonResponse({
            "status": "error",
            "expired": True,
            "redirect_url": cancel_url,
            "message": "انتهت مهلة رمز التحقق (10 دقائق) وتم إغلاق العملية تلقائياً.",
        }, status=400)

    otp_code = (request.POST.get("code") or request.POST.get("OTP") or request.POST.get("otp") or "").strip()
    if not otp_code and request.body:
        try:
            body_json = json.loads(request.body.decode("utf-8"))
            otp_code = str(body_json.get("OTP") or body_json.get("code") or body_json.get("otp") or "").strip()
        except Exception:
            pass

    client = SyriatelCashClient(tx.config)
    try:
        updated_tx, _ = client.payment_confirmation(tx, otp_code=otp_code)
        redirect_url, _ = _build_syriatel_redirect_urls(updated_tx)
        return JsonResponse({
            "status": "ok",
            "message": "تم تأكيد الدفع عبر سيريتل كاش بنجاح!",
            "transaction_id": updated_tx.transaction_id,
            "is_paid": updated_tx.is_paid,
            "tx_status": updated_tx.status,
            "redirect_url": redirect_url,
        })
    except SyriatelCashError as exc:
        tx.refresh_from_db()
        _, cancel_url = _build_syriatel_redirect_urls(tx)
        return JsonResponse({
            "status": "error",
            "otp_tries_remaining": tx.otp_tries_remaining,
            "delivery_uncertain": tx.delivery_uncertain,
            "expired": tx.status == SyriatelCashTransaction.Status.EXPIRED,
            "failed": tx.status == SyriatelCashTransaction.Status.FAILED,
            "redirect_url": cancel_url if tx.status in (SyriatelCashTransaction.Status.EXPIRED, SyriatelCashTransaction.Status.FAILED) else "",
            "message": str(exc),
        }, status=400)


@login_required
@require_POST
def syriatel_resend_otp_ajax(request, transaction_id: str):
    """
    AJAX endpoint for Syriatel Cash Step 4 (`resendOTP`).
    """
    tx = get_object_or_404(SyriatelCashTransaction, transaction_id=str(transaction_id))
    _ensure_syriatel_tx_access(request, tx)
    is_expired, rem_sec = _expire_syriatel_tx_if_needed(tx)
    if is_expired:
        _, cancel_url = _build_syriatel_redirect_urls(tx)
        return JsonResponse({
            "status": "error",
            "expired": True,
            "redirect_url": cancel_url,
            "message": "انتهت صلاحية العملية ولا يمكن إعادة إرسال الرمز.",
        }, status=400)

    client = SyriatelCashClient(tx.config)
    try:
        client.resend_otp(tx)
        tx.refresh_from_db()
        return JsonResponse({
            "status": "ok",
            "message": "تمت إعادة إرسال رمز التحقق إلى رقم هاتفك بنجاح.",
            "transaction_id": tx.transaction_id,
            "resend_count": tx.resend_count,
            "remaining_seconds": rem_sec,
        })
    except SyriatelCashError as exc:
        tx.refresh_from_db()
        return JsonResponse({
            "status": "error",
            "delivery_uncertain": tx.delivery_uncertain,
            "message": str(exc),
        }, status=400)


@login_required
def syriatel_transaction_status_ajax(request, transaction_id: str):
    """
    Returns live transaction state, remaining OTP seconds, and triggers due 2-minute
    connection-drop retry if `delivery_uncertain` is active.
    """
    tx = get_object_or_404(SyriatelCashTransaction, transaction_id=str(transaction_id))
    _ensure_syriatel_tx_access(request, tx)
    if tx.delivery_uncertain:
        client = SyriatelCashClient(tx.config)
        client.execute_scheduled_retry(tx)
        tx.refresh_from_db()

    is_expired, remaining_seconds = _expire_syriatel_tx_if_needed(tx)
    success_url, cancel_url = _build_syriatel_redirect_urls(tx)

    if tx.is_paid:
        return JsonResponse({
            "status": "ok",
            "is_paid": True,
            "tx_status": tx.status,
            "transaction_id": tx.transaction_id,
            "redirect_url": success_url,
            "message": "تم تأكيد الدفع بنجاح!",
        })

    if is_expired:
        return JsonResponse({
            "status": "expired",
            "expired": True,
            "is_paid": False,
            "tx_status": tx.status,
            "transaction_id": tx.transaction_id,
            "redirect_url": cancel_url,
            "message": "انتهت مهلة الدفع (10 دقائق) وتم إغلاق العملية تلقائياً.",
        })

    return JsonResponse({
        "status": "ok",
        "is_paid": False,
        "tx_status": tx.status,
        "transaction_id": tx.transaction_id,
        "remaining_seconds": remaining_seconds,
        "delivery_uncertain": tx.delivery_uncertain,
        "otp_tries_remaining": tx.otp_tries_remaining,
    })


# ══════════════════════════════════════════════════════════════════════════════
# ADMIN CONTROL PANEL VIEWS (Config, IP Whitelist Info, Token Test, Links, Logs)
# ══════════════════════════════════════════════════════════════════════════════

@login_required
def syriatel_admin_dashboard_view(request):
    if not _is_staff_or_admin(request.user):
        return redirect("dashboard")

    store = getattr(request, "store", None)
    cfg = _get_or_create_default_syriatel_config(store=store)
    transactions = SyriatelCashTransaction.objects.filter(config=cfg).order_by("-created_at")[:30]
    logs = SyriatelCashApiLog.objects.all().order_by("-created_at")[:40]
    refund_alerts = SyriatelCashTransaction.objects.filter(config=cfg, needs_syriatel_refund_review=True).order_by("-created_at")[:10]

    outbound_ip = ""
    if request.GET.get("detect_ip") == "1":
        try:
            client = SyriatelCashClient(cfg)
            proxies = {"http": client.proxy_url, "https": client.proxy_url} if client.proxy_url else None
            outbound_ip = requests.get("https://api4.ipify.org", proxies=proxies, timeout=4).text.strip()
        except Exception:
            outbound_ip = ""

    return render(
        request,
        "payments/syriatel/dashboard.html",
        {
            "config": cfg,
            "transactions": transactions,
            "logs": logs,
            "refund_alerts": refund_alerts,
            "outbound_ip": outbound_ip,
        },
    )


@login_required
@require_POST
def syriatel_admin_save_config_view(request):
    if not _is_staff_or_admin(request.user):
        return redirect("dashboard")

    store = getattr(request, "store", None)
    cfg = _get_or_create_default_syriatel_config(store=store)

    merchant_msisdn = normalize_digits(request.POST.get("merchant_msisdn") or cfg.merchant_msisdn)
    username = (request.POST.get("username") or cfg.username).strip()
    password = (request.POST.get("password") or "").strip()
    base_url = (request.POST.get("base_url") or cfg.base_url).strip().rstrip("/")
    msisdn_format = (request.POST.get("msisdn_format") or "auto").strip()

    creds_changed = False
    if merchant_msisdn != cfg.merchant_msisdn:
        cfg.merchant_msisdn = merchant_msisdn
    if username != cfg.username:
        cfg.username = username
        creds_changed = True
    if password and password != cfg.password:
        cfg.password = password
        creds_changed = True
    if base_url:
        if not base_url.startswith(("http://", "https://")):
            base_url = f"https://{base_url}"
        cfg.base_url = base_url

    extra = dict(cfg.extra_settings or {})
    if msisdn_format in ("auto", "local_09", "intl_963"):
        extra["msisdn_format"] = msisdn_format
    extra["verify_ssl"] = request.POST.get("verify_ssl") in ("on", "1", "true", "True")
    proxy_url = (request.POST.get("proxy_url") or "").strip()
    if proxy_url:
        extra["proxy_url"] = proxy_url
    else:
        extra.pop("proxy_url", None)
    cfg.extra_settings = extra

    if creds_changed:
        cfg.cached_token = ""
        cfg.token_expires_at = None
    cfg.save()

    # Synchronize corresponding PaymentGatewayIntegration if present
    gw_qs = PaymentGatewayIntegration.all_objects.filter(
        provider=PaymentGatewayIntegration.Provider.SYRIATEL_CASH,
        store=store,
    )
    gw = gw_qs.first()
    if gw:
        gw.terminal_id = cfg.merchant_msisdn
        gw.base_url = cfg.base_url
        gw.api_key = cfg.username
        if password:
            gw.api_secret = password
        gw_settings = dict(gw.settings or {})
        gw_settings.update(extra)
        if not proxy_url:
            gw_settings.pop("proxy_url", None)
        gw.settings = gw_settings
        gw.save()

    messages.success(request, "تم حفظ إعدادات التاجر لبوابة سيريتل كاش ومزامنتها بنجاح.")
    return redirect("syriatel_admin_dashboard")


@login_required
@require_POST
def syriatel_admin_test_token_view(request):
    """
    Tests `getToken` connectivity. By default reuses the active 15-minute token per PDF Page 2
    unless `force_refresh == '1'` is explicitly requested by the admin.
    """
    if not _is_staff_or_admin(request.user):
        return redirect("dashboard")

    store = getattr(request, "store", None)
    cfg = _get_or_create_default_syriatel_config(store=store)
    force = request.POST.get("force_refresh") == "1"
    client = SyriatelCashClient(cfg)

    try:
        token = client.get_token(force_refresh=force)
        cfg.refresh_from_db()
        rem = cfg.token_remaining_seconds
        messages.success(
            request,
            f"نجح الاتصال ببوابة سيريتل كاش ({client._resolve_endpoint_url('getToken')}) وتم تفعيل الجلسة بنجاح (متبقي: {rem} ثانية).",
        )
    except SyriatelCashError as exc:
        out_ip = ""
        try:
            proxies = {"http": client.proxy_url, "https": client.proxy_url} if client.proxy_url else None
            out_ip = requests.get("https://api4.ipify.org", proxies=proxies, timeout=3).text.strip()
        except Exception:
            out_ip = ""
        ip_note = f" | IP الصادر: {out_ip}" if out_ip else ""
        messages.error(request, f"فشل استدعاء getToken ({client._resolve_endpoint_url('getToken')}){ip_note} — السبب: {exc.admin_message}")
    except Exception as exc:
        messages.error(request, f"تعذر الاتصال بخادم سيريتل كاش ({client._resolve_endpoint_url('getToken')}): {type(exc).__name__}: {exc}")

    return redirect("syriatel_admin_dashboard")


@login_required
@require_POST
def syriatel_admin_create_link_view(request):
    if not _is_staff_or_admin(request.user):
        return redirect("dashboard")

    store = getattr(request, "store", None)
    cfg = _get_or_create_default_syriatel_config(store=store)
    amount_str = (request.POST.get("amount") or "0").strip()
    ttl_str = (request.POST.get("ttl_minutes") or "15").strip()
    ttl_minutes = int(ttl_str) if (ttl_str.isdigit() and int(ttl_str) > 0) else 15

    client = SyriatelCashClient(cfg)
    try:
        tx = client.create_checkout_transaction(
            amount_syp=amount_str,
            user=request.user,
            ttl_minutes=ttl_minutes,
        )
        from django.urls import reverse

        pay_url = request.build_absolute_uri(reverse("syriatel_checkout", args=[tx.transaction_id]))
        messages.success(
            request,
            f"تم إنشاء عملية سيريتل كاش رقم #{tx.transaction_id} بمبلغ {tx.amount:,} ل.س. رابط الدفع: {pay_url}",
        )
    except Exception as exc:
        messages.error(request, f"تعذر إنشاء رابط الدفع: {exc}")

    return redirect("syriatel_admin_dashboard")
