import os
from decimal import Decimal
from django.db import migrations


LIVE_BASE_URL = "https://merchants.syriatel.sy:1443/ePayment_external_Json/rs/ePaymentExternalModule"
MERCHANT_MSISDN = "0936369425"
DEFAULT_LOGO_URL = "/static/site/img/brands/syriatel-cash.png"


def activate_live_syriatel_cash(apps, schema_editor):
    """
    Ensure live Syriatel Cash V2 PaymentGatewayIntegration, SyriatelCashConfig,
    and PaymentMethod exist and are active for merchant MSISDN 0936369425.
    API username/password are read strictly from environment variables (never hardcoded).
    """
    PaymentGatewayIntegration = apps.get_model("payments", "PaymentGatewayIntegration")
    PaymentMethod = apps.get_model("payments", "PaymentMethod")
    SyriatelCashConfig = apps.get_model("payments", "SyriatelCashConfig")
    Currency = apps.get_model("common", "Currency")

    env_user = (os.environ.get("SYRIATEL_CASH_USERNAME") or "").strip()
    env_pass = (os.environ.get("SYRIATEL_CASH_PASSWORD") or "").strip()
    env_merchant = (os.environ.get("SYRIATEL_CASH_MERCHANT_MSISDN") or MERCHANT_MSISDN).strip()
    env_base_url = (os.environ.get("SYRIATEL_CASH_BASE_URL") or LIVE_BASE_URL).strip().rstrip("/")
    env_mode = (os.environ.get("SYRIATEL_CASH_MODE") or "live").strip().lower()
    if env_mode not in ("live", "sandbox"):
        env_mode = "live"

    gw = PaymentGatewayIntegration.objects.filter(provider="syriatel_cash", store__isnull=True).first()
    if not gw:
        gw = PaymentGatewayIntegration.objects.create(
            store=None,
            provider="syriatel_cash",
            name="سيريتل كاش (Syriatel Cash)",
            mode=env_mode,
            is_active=True,
            is_coming_soon=False,
            is_maintenance_mode=False,
            can_deposit=True,
            can_withdraw=False,
            base_url=env_base_url,
            terminal_id=env_merchant,
            api_key=env_user,
            api_secret=env_pass,
            settings={
                "msisdn_format": "auto",
                "verify_ssl": True,
                "logo_url": DEFAULT_LOGO_URL,
            },
        )
    else:
        gw.name = "سيريتل كاش (Syriatel Cash)"
        gw.mode = env_mode
        gw.is_active = True
        gw.is_coming_soon = False
        gw.is_maintenance_mode = False
        gw.can_deposit = True
        gw.base_url = env_base_url
        gw.terminal_id = env_merchant
        if env_user:
            gw.api_key = env_user
        if env_pass:
            gw.api_secret = env_pass
        settings_obj = dict(gw.settings or {})
        settings_obj.setdefault("msisdn_format", "auto")
        settings_obj.setdefault("verify_ssl", True)
        settings_obj.setdefault("logo_url", DEFAULT_LOGO_URL)
        gw.settings = settings_obj
        gw.save()

    cfg = (
        SyriatelCashConfig.objects.filter(store__isnull=True, merchant_msisdn=env_merchant).first()
        or SyriatelCashConfig.objects.filter(store__isnull=True).order_by("-updated_at").first()
    )
    if not cfg:
        cfg = SyriatelCashConfig.objects.create(
            store=None,
            merchant_msisdn=env_merchant,
            username=env_user or gw.api_key,
            password=env_pass or gw.api_secret,
            base_url=env_base_url,
            is_active=True,
            extra_settings={"msisdn_format": "auto", "verify_ssl": True},
        )
    else:
        changed = False
        if env_merchant and cfg.merchant_msisdn != env_merchant:
            cfg.merchant_msisdn = env_merchant
            changed = True
        effective_user = env_user or gw.api_key
        effective_pass = env_pass or gw.api_secret
        if effective_user and cfg.username != effective_user:
            cfg.username = effective_user
            cfg.cached_token = ""
            cfg.token_expires_at = None
            changed = True
        if effective_pass and cfg.password != effective_pass:
            cfg.password = effective_pass
            cfg.cached_token = ""
            cfg.token_expires_at = None
            changed = True
        if cfg.base_url != env_base_url:
            cfg.base_url = env_base_url
            cfg.cached_token = ""
            cfg.token_expires_at = None
            changed = True
        if not cfg.is_active:
            cfg.is_active = True
            changed = True
        if changed:
            cfg.save()

    pm = PaymentMethod.objects.filter(gateway=gw, store__isnull=True).first()
    if not pm:
        pm = PaymentMethod.objects.create(
            store=None,
            gateway=gw,
            name="سيريتل كاش (Syriatel Cash)",
            method_type="بوابة دفع إلكترونية",
            description="دفع وشحن فوري مباشر عبر بوابة سيريتل كاش (Syriatel Cash)",
            deposit_instructions="أدخل رقم هاتف سيريتل كاش الخاص بك لتصلك رسالة SMS برمز التحقق (OTP).",
            can_deposit=True,
            can_withdraw=False,
            is_active=True,
            is_maintenance_mode=False,
            deposit_min_amount=Decimal("0.01"),
            deposit_max_amount=Decimal("10000.00"),
            deposit_fee_settings={"fixed": 0, "percent": 0, "min": 0, "max": 0, "enabled": False},
        )
    else:
        pm.name = "سيريتل كاش (Syriatel Cash)"
        pm.can_deposit = True
        pm.is_active = True
        pm.is_maintenance_mode = False
        pm.save()

    curr_qs = Currency.objects.filter(code__in=["USD", "SYP"], is_active=True)
    if curr_qs.exists():
        pm.supported_currencies.add(*curr_qs)


class Migration(migrations.Migration):

    dependencies = [
        ("payments", "0046_syriatelcashapilog_and_more"),
        ("common", "0001_initial"),
    ]

    operations = [
        migrations.RunPython(activate_live_syriatel_cash, migrations.RunPython.noop),
    ]
