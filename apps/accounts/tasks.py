from celery import shared_task
from django.utils import timezone
from datetime import timedelta
from decimal import Decimal
from apps.accounts.models import User, ActivityLog
from apps.accounts.services import send_brevo_email

@shared_task
def cleanup_unverified_users_task():
    """
    Deletes users who haven't verified their email within 7 days (1 week).
    Sends a reminder email to users who haven't verified within 5 days.
    """
    now = timezone.now()
    
    # 1. Cleanup: Older than 7 days (1 week)
    threshold_delete = now - timedelta(days=7)
    unverified_to_delete = User.objects.filter(
        email_verified=False, 
        is_staff=False,
        is_superuser=False,
        date_joined__lt=threshold_delete
    )
    
    count_deleted = 0
    for user in unverified_to_delete:
        # Safety guards: Never delete users who have money, orders, deposits, or stores
        has_balance = user.wallets.filter(available_balance__gt=0).exists() or user.wallets.filter(held_balance__gt=0).exists()
        has_orders = hasattr(user, "orders") and user.orders.exists()
        has_deposits = hasattr(user, "deposit_requests") and user.deposit_requests.exists()
        has_stores = hasattr(user, "owned_stores") and user.owned_stores.exists()

        if has_balance or has_orders or has_deposits or has_stores:
            # Preserve account and financial integrity; simply deactivate instead of hard delete
            user.is_active = False
            user.save(update_fields=["is_active"])
            continue

        email = user.email
        name = user.get_full_name() or email
        subject = "إشعار حذف الحساب لعدم التفعيل | Raqamiyat"
        html_content = f"""
        <div dir="rtl" style="font-family: sans-serif; max-width: 500px; margin: 0 auto; padding: 20px; border: 1px solid #eee; border-radius: 10px;">
            <h2 style="color: #ef4444;">رقميات | RAQAMIYAT</h2>
            <p>مرحباً {name}،</p>
            <p>نحيطك علماً بأنه تم حذف حسابك ({email}) نظراً لعدم إتمام عملية تفعيل البريد الإلكتروني خلال المهلة المحددة (أسبوع كامل - 7 أيام).</p>
            <p>إذا كنت لا تزال ترغب في استخدام خدماتنا، يمكنك إنشاء حساب جديد في أي وقت.</p>
            <hr>
            <p style="font-size: 12px; color: #999;">© 2026 مؤسسة رامي قصاص بن ماهر لخدمات الوساطة الرقمية.</p>
        </div>
        """
        send_brevo_email(email, name, subject, html_content)
        user.delete()
        count_deleted += 1
    
    # 2. Reminders: Between 5 and 7 days
    threshold_remind = now - timedelta(days=5)
    
    users_to_remind = User.objects.filter(
        email_verified=False,
        is_staff=False,
        date_joined__lt=threshold_remind,
        date_joined__gt=threshold_delete
    ).exclude(activities__action="deletion_reminder_sent")
    
    count_reminded = 0
    for user in users_to_remind:
        subject = "تنبيه: تبقت مهلة لتفعيل حسابك | Raqamiyat"
        html_content = f"""
        <div dir="rtl" style="font-family: sans-serif; max-width: 500px; margin: 0 auto; padding: 20px; border: 1px solid #eee; border-radius: 10px;">
            <h2 style="color: #f59e0b;">رقميات | RAQAMIYAT</h2>
            <p>مرحباً {user.get_full_name() or user.email}،</p>
            <p>نلاحظ أنك لم تقم بتفعيل حسابك بعد. يرجى العلم أنه سيتم حذف الحساب تلقائياً بعد مرور أسبوع كامل (7 أيام) على إنشائه إذا لم يتم التحقق من البريد الإلكتروني.</p>
            <p style="font-weight: bold;">يرجى تسجيل الدخول وإدخال رمز التحقق لتجنب حذف بياناتك.</p>
            <hr>
            <p style="font-size: 12px; color: #999;">إذا قمت بالتفعيل بالفعل، يرجى تجاهل هذا البريد.</p>
        </div>
        """
        if send_brevo_email(user.email, user.get_full_name() or user.email, subject, html_content):
            ActivityLog.objects.create(user=user, action="deletion_reminder_sent", description="Sent 5d deletion warning")
            count_reminded += 1
            
    return f"Deleted {count_deleted} users, Reminded {count_reminded} users."

@shared_task
def reset_daily_limits_task():
    """
    Resets daily deposit and withdrawal usage for all users.
    Should be scheduled to run at 12:00 AM Syria time (9:00 PM UTC).
    """
    now = timezone.now()
    updated_count = User.objects.all().update(
        daily_deposit_usage=Decimal("0.00"),
        daily_withdrawal_usage=Decimal("0.00"),
        last_limit_reset=now
    )
    return f"Reset daily limits for {updated_count} users at {now}."


@shared_task
def scheduled_backup_task():
    """
    Hourly scheduled backup task.
    Reads configuration from Django cache (set via control_backup view).
    Generates a ZIP with the configured models and sends it to the configured email.
    """
    import io
    import json
    import zipfile
    import base64
    import datetime
    from django.core import serializers
    from django.apps import apps as django_apps
    from django.core.cache import cache

    schedule_enabled = cache.get("backup_schedule_enabled", False)
    if not schedule_enabled:
        return "Scheduled backup is disabled. Skipping."

    schedule_frequency = cache.get("backup_schedule_frequency", "hourly")
    last_run_timestamp = cache.get("backup_last_run_timestamp", 0)
    import time
    now_ts = time.time()

    freq_intervals = {
        "hourly": 3600,
        "every_3_hours": 10800,
        "every_6_hours": 21600,
        "every_12_hours": 43200,
        "daily": 86400,
        "weekly": 604800,
    }
    interval = freq_intervals.get(schedule_frequency, 3600)
    if last_run_timestamp and (now_ts - last_run_timestamp) < (interval - 300):
        return f"Skipping backup: frequency '{schedule_frequency}' interval not elapsed yet."

    email_address = cache.get("backup_schedule_email", "")
    backup_targets = cache.get("backup_schedule_targets", [])

    if not email_address:
        return "No email configured for scheduled backup. Skipping."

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

    try:
        zip_buffer = io.BytesIO()
        total_records = 0
        manifest = {
            "backup_time": datetime.datetime.now().isoformat(),
            "initiated_by": "scheduled_task",
            "targets": [],
        }

        with zipfile.ZipFile(zip_buffer, "w", zipfile.ZIP_DEFLATED) as zf:
            for key, (app_label, model_name, label) in BACKUP_MODELS.items():
                if key not in backup_targets:
                    continue
                try:
                    Model = django_apps.get_model(app_label, model_name)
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
        zip_b64 = base64.b64encode(zip_buffer.read()).decode("utf-8")

        now_str = datetime.datetime.now().strftime("%Y-%m-%d_%H-%M")
        filename = f"backup_{now_str}.zip"

        included_labels = [BACKUP_MODELS[t][2] for t in backup_targets if t in BACKUP_MODELS]
        html_content = f"""
        <div dir="rtl" style="font-family: Arial, sans-serif; max-width: 600px; margin: auto;">
            <h2 style="color: #06b6d4;">📦 نسخة احتياطية مجدولة — كل ساعة</h2>
            <p>تم إنشاء النسخة الاحتياطية التلقائية بنجاح في <strong>{now_str}</strong>.</p>
            <ul>
                <li>عدد السجلات المُصدَّرة: <strong>{total_records:,}</strong></li>
                <li>البيانات المُضمَّنة: {', '.join(included_labels)}</li>
            </ul>
            <p style="font-size: 12px; color: #999;">هذا البريد يُرسل تلقائياً كل ساعة. الملف المرفق بصيغة ZIP.</p>
        </div>
        """

        send_brevo_email(
            to_email=email_address,
            to_name="مدير الموقع",
            subject=f"📦 نسخة احتياطية مجدولة — {now_str}",
            html_content=html_content,
            attachments=[{
                "name": filename,
                "content": zip_b64,
                "type": "application/zip",
            }]
        )

        cache.set("backup_last_run_timestamp", now_ts, timeout=None)
        return f"Scheduled backup sent to {email_address}. Records: {total_records}"

    except Exception as e:
        return f"Scheduled backup FAILED: {str(e)}"


@shared_task
def auto_cancel_expired_pending_orders_task():
    """
    Periodically checks and auto-cancels orders that remain in PENDING status for more than 5 minutes.
    If the order has an initiated Paymera payment, queries Paymera first to ensure no completed
    payments are cancelled, and finalizes any late-accepted payments.
    """
    from apps.orders.services import auto_cancel_expired_pending_orders
    stats = auto_cancel_expired_pending_orders(max_minutes=5)
    return f"Auto-cancelled pending orders: checked={stats.get('checked')}, cancelled={stats.get('cancelled')}, finalized={stats.get('finalized')}, errors={stats.get('errors')}."


@shared_task
def sync_pending_api_orders_task():
    """
    Periodically checks pending and processing API orders against providers using centralized sync service.
    Supports both platform orders and sub-store orders.
    Updates order statuses (COMPLETED, CANCELLED) and automatically refunds customer wallets
    if the order is rejected or cancelled by the provider.
    Also ensures abandoned pending orders (> 5 minutes) are cancelled automatically.
    """
    from apps.orders.sync_service import sync_pending_orders_batch
    from apps.orders.services import auto_cancel_expired_pending_orders

    # Auto-cancel expired pending orders (> 5 minutes)
    try:
        auto_cancel_expired_pending_orders(max_minutes=5)
    except Exception as exc:
        pass

    res = sync_pending_orders_batch(limit=100)
    checked = res.get("checked", 0)
    updated = res.get("updated", 0)
    errors = res.get("errors", 0)
    return f"Checked {checked} API orders, updated {updated}, errors {errors}."


@shared_task
def sync_alkasr_catalog_periodic_task():
    """
    Periodically synchronizes catalog with Alkasr VIP provider every minute:
    - Automatically imports new products with configured default profit margins.
    - Applies luxury branding and logo images automatically.
    - Automatically disables/hides products that are ended, out of stock, or hidden from Alkasr.
    - Synchronizes availability to main platform and tenant sub-stores.
    """
    from django.core.cache import cache
    from apps.providers.models import ProviderProfile
    from apps.common.tenant_utils import bypass_tenant_filter
    from services.provider.manager import ProviderManager
    from django.db.models import Q

    # Distributed lock via cache to prevent overlapping runs if sync takes > 25s
    lock_key = "lock_sync_alkasr_catalog_periodic"
    acquired = True
    try:
        acquired = cache.add(lock_key, "locked", timeout=25)
        if not acquired:
            return "Skipped: another sync task is currently running."
    except Exception:
        pass

    try:
        with bypass_tenant_filter():
            # For platform (store=None), pick the primary active profile
            platform_profile = ProviderProfile.all_objects.filter(
                store__isnull=True,
                is_active=True
            ).order_by("-updated_at").first()

            # For tenant sub-stores, pick active profiles
            sub_store_profiles = list(
                ProviderProfile.all_objects.filter(
                    store__isnull=False,
                    is_active=True
                ).distinct()
            )

            profiles = ([platform_profile] if platform_profile else []) + sub_store_profiles

        if not profiles:
            return "No active Alkasr provider profiles found."

        results = []
        for profile in profiles:
            try:
                stats = ProviderManager.sync_catalog(profile)
                results.append(f"Profile {profile.id}: {stats}")
            except Exception as e:
                results.append(f"Profile {profile.id} error: {str(e)}")

        return "; ".join(results)
    finally:
        try:
            cache.delete(lock_key)
        except Exception:
            pass



@shared_task
def retry_syriatel_cash_transaction_task(tx_pk):
    """
    Retries a Syriatel Cash API request whose HTTP response was not delivered,
    using the exact same `transactionID` and same parameters once every 2 minutes
    within the 10-minute OTP validity window starting from `first_request_sent_at`
    (Syriatel E_Payment APIs Documentation, Page 5 Note).
    """
    from apps.payments.models import SyriatelCashTransaction
    from apps.payments.syriatel_cash import SyriatelCashClient

    tx = SyriatelCashTransaction.objects.select_related("config").filter(pk=tx_pk).first()
    if not tx or not tx.delivery_uncertain:
        return "No pending retry needed."
    client = SyriatelCashClient(tx.config)
    res = client.execute_scheduled_retry(tx)
    return f"Syriatel tx {tx.transaction_id} retry result: {res.get('status')}"


@shared_task
def sweep_syriatel_cash_pending_retries_task():
    """
    Periodic sweep that processes any due 2-minute Syriatel Cash connection-drop retries
    within their 10-minute OTP validity period.
    """
    from apps.payments.models import SyriatelCashTransaction
    from apps.payments.syriatel_cash import SyriatelCashClient

    now = timezone.now()
    due_txs = list(
        SyriatelCashTransaction.objects.select_related("config")
        .filter(delivery_uncertain=True)
        .order_by("next_retry_at")[:50]
    )
    processed = 0
    for tx in due_txs:
        if tx.next_retry_at and now < tx.next_retry_at:
            continue
        try:
            client = SyriatelCashClient(tx.config)
            client.execute_scheduled_retry(tx)
            processed += 1
        except Exception:
            pass
    return f"Swept {processed} due Syriatel Cash retries."
