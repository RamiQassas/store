"""
Syriatel Cash E-Payment APIs Official Integration Engine
Implements exact specification from 'E_Payment APIs Documentation For External Parties':

1. First step: `getToken` (POST JSON)
   - Inputs: `username`, `password`
   - Outputs: `errorCode`, `errorDesc`, `token`
   - Token is valid for 15 minutes since generation time and MUST be reused across requests while valid.
   - Calling `getToken` expires any previous token immediately.
   - If `errorCode != 0`, there is no valid output token.

2. Second step: `paymentRequest` (POST JSON)
   - Inputs: `customerMSISDN`, `merchantMSISDN`, `amount`, `transactionID`, `token`
   - Outputs: `errorCode`, `errorDesc`
   - Sends SMS with OTP (valid for 10 minutes), payment amount + Syriatel fee, and external party name.

3. Third step: `paymentConfirmation` (POST JSON)
   - Inputs: `OTP`, `merchantMSISDN`, `transactionID`, `token`
   - Outputs: `errorCode`, `errorDesc`
   - Deducts (amount + fee) from customer wallet and credits amount to merchant account.

4. Fourth step: `resendOTP` (POST JSON)
   - Inputs: `merchantMSISDN`, `transactionID`, `token`
   - Outputs: `errorCode`, `errorDesc`

5. Mandatory Retry Policy on Undelivered HTTP Response (Page 5 Note):
   - For all APIs, if the HTTP response is not delivered to the caller (e.g. connection problem while
     response is being sent), retry sending the request with the SAME `transactionID` and SAME parameters
     once every 2 minutes within the 10-minute OTP validity period starting from the time of first sent
     `paymentRequest`. Syriatel returns the same result of the first reached request.
"""

import hashlib
import json
import logging
import os
import random
import time
from datetime import datetime, timedelta, timezone as dt_timezone
from decimal import Decimal
from typing import Any, Callable, Dict, Optional, Tuple
try:
    from zoneinfo import ZoneInfo
except Exception:
    ZoneInfo = None

import requests
from django.conf import settings
from django.core.cache import cache
from django.db import transaction
from django.utils import timezone

logger = logging.getLogger(__name__)


# ══════════════════════════════════════════════════════════════════════════════
# 1. OFFICIAL SYRIATEL CASH ERROR CATALOG (Pages 2, 3, 4, 5)
# ══════════════════════════════════════════════════════════════════════════════

SYRIATEL_DAILY_EXPENDITURE_LIMIT_SYP = 50000
SYRIATEL_TOKEN_VALIDITY_SECONDS = 15 * 60          # 15 minutes (Page 2)
SYRIATEL_TOKEN_SAFETY_BUFFER_SECONDS = 30          # Refresh 30s before 15m expiry
SYRIATEL_OTP_VALIDITY_SECONDS = 10 * 60            # 10 minutes (Page 3)
SYRIATEL_RETRY_INTERVAL_SECONDS = 2 * 60           # Every 2 minutes (Page 5 Note)
SYRIATEL_MAX_INVALID_OTP_TRIES = 3                 # 3 different invalid OTPs -> -95 (Page 4)

SYRIATEL_GSM_LOCAL_PREFIXES = ("093", "098", "099")


def _get_damascus_tz():
    if ZoneInfo is not None:
        try:
            return ZoneInfo("Asia/Damascus")
        except Exception:
            pass
    return dt_timezone(timedelta(hours=3))


def get_syriatel_damascus_day_bounds(now: Optional[datetime] = None) -> Tuple[datetime, datetime]:
    """
    Returns (start_of_day, end_of_day) in Asia/Damascus timezone, resetting daily at 12:00 AM Syria time.
    """
    damascus_tz = _get_damascus_tz()
    ref = now or timezone.now()
    if timezone.is_naive(ref):
        ref = ref.replace(tzinfo=dt_timezone.utc)
    local_now = ref.astimezone(damascus_tz)
    day_start = local_now.replace(hour=0, minute=0, second=0, microsecond=0)
    day_end = day_start + timedelta(days=1)
    return day_start, day_end


def get_syriatel_daily_usage_syp(user, now: Optional[datetime] = None) -> int:
    """
    Returns total PAID Syriatel Cash amount (SYP) for `user` during the current Syria calendar day
    (resets at 12:00 AM Asia/Damascus).
    """
    if not user or not getattr(user, "pk", None):
        return 0
    from django.db.models import Q, Sum
    from apps.payments.models import SyriatelCashTransaction

    day_start, day_end = get_syriatel_damascus_day_bounds(now=now)
    agg = (
        SyriatelCashTransaction.objects.filter(
            user=user,
            status=SyriatelCashTransaction.Status.PAID,
        )
        .filter(
            Q(confirmed_at__gte=day_start, confirmed_at__lt=day_end)
            | Q(confirmed_at__isnull=True, created_at__gte=day_start, created_at__lt=day_end)
        )
        .aggregate(total=Sum("amount"))
    )
    return int(agg.get("total") or 0)


def check_syriatel_daily_limit(user, amount_syp: int, now: Optional[datetime] = None) -> int:
    """
    Enforces the strict 50,000 SYP daily limit per user (resets at 12:00 AM Syria time).
    Returns remaining allowance after this transaction if allowed; otherwise raises SyriatelCashError.
    """
    amt = int(amount_syp or 0)
    if amt > SYRIATEL_DAILY_EXPENDITURE_LIMIT_SYP:
        raise SyriatelCashError.local(
            "SYR-1012",
            f"تم تجاوز الحد اليومي المسموح به ({SYRIATEL_DAILY_EXPENDITURE_LIMIT_SYP:,} ليرة سورية يومياً).",
            action="daily_limit_exceeded",
        )
    used_today = get_syriatel_daily_usage_syp(user, now=now)
    if used_today + amt > SYRIATEL_DAILY_EXPENDITURE_LIMIT_SYP:
        raise SyriatelCashError.local(
            "SYR-1012",
            f"تم تجاوز الحد اليومي المسموح به ({SYRIATEL_DAILY_EXPENDITURE_LIMIT_SYP:,} ليرة سورية يومياً).",
            action="daily_limit_exceeded",
        )
    return max(0, SYRIATEL_DAILY_EXPENDITURE_LIMIT_SYP - (used_today + amt))

SYRIATEL_STAGE_BASE_URL = "https://merchants.syriatel.sy:1443/ePayment_external_Json_test/rs/ePaymentExternalModule"
SYRIATEL_PROD_BASE_URL = "https://merchants.syriatel.sy:1443/ePayment_external_Json/rs/ePaymentExternalModule"
_LEGACY_SYRIATEL_PLACEHOLDER_URLS = {
    "",
    "https://merchants.syriatel.sy",
    "https://merchants.syriatel.sy/api",
    "http://merchants.syriatel.sy",
    "http://merchants.syriatel.sy/api",
}


def normalize_syriatel_base_url(raw_url: str) -> str:
    cleaned = str(raw_url or "").strip().rstrip("/")
    if cleaned.lower() in _LEGACY_SYRIATEL_PLACEHOLDER_URLS:
        env_url = (
            getattr(settings, "SYRIATEL_CASH_BASE_URL", "")
            or os.environ.get("SYRIATEL_CASH_BASE_URL", "")
        ).strip().rstrip("/")
        if env_url and env_url.lower() not in _LEGACY_SYRIATEL_PLACEHOLDER_URLS:
            return env_url
        return SYRIATEL_PROD_BASE_URL
    return cleaned


SYRIATEL_ERROR_CATALOG: Dict[int, Dict[str, Any]] = {
    0: {
        "message_ar": "تمت العملية بنجاح.",
        "action": "success",
    },
    -3: {
        "message_ar": "المبلغ غير صالح.",
        "action": "invalid_amount",
    },
    -4: {
        "message_ar": "رقم الهاتف غير صالح.",
        "action": "invalid_customer_msisdn",
    },
    -6: {
        "message_ar": "رقم الهاتف غير مفعل.",
        "action": "customer_inactive",
    },
    -7: {
        "message_ar": "الخدمة غير متاحة حالياً.",
        "action": "merchant_inactive",
    },
    -8: {
        "message_ar": "لا توجد محفظة سيريتل كاش لهذا الرقم.",
        "action": "customer_no_wallet",
    },
    -10: {
        "message_ar": "الخدمة غير متاحة حالياً.",
        "action": "merchant_no_wallet",
    },
    -13: {
        "message_ar": "الرصيد غير كافٍ في محفظة سيريتل كاش.",
        "action": "insufficient_balance",
    },
    -17: {
        "message_ar": "تم تجاوز الحد اليومي المسموح به.",
        "action": "daily_limit_exceeded",
    },
    -95: {
        "message_ar": "تم تجاوز الحد الأقصى لمحاولات رمز التحقق.",
        "action": "otp_tries_exceeded",
    },
    -96: {
        "message_ar": "رمز التحقق غير صحيح.",
        "action": "invalid_otp",
    },
    -97: {
        "message_ar": "العملية غير صالحة أو منتهية الصلاحية.",
        "action": "invalid_or_expired_transaction",
    },
    -98: {
        "message_ar": "انتهت صلاحية العملية.",
        "action": "expired_transaction",
    },
    -99: {
        "message_ar": "يرجى إدخال جميع البيانات المطلوبة.",
        "action": "null_parameters",
    },
    -100: {
        "message_ar": "تعذر إتمام العملية، يرجى المحاولة لاحقاً.",
        "action": "technical_error",
    },
    -101: {
        "message_ar": "تعذر إتمام العملية، يرجى المحاولة من جديد.",
        "action": "duplicated_transaction_id",
    },
    -102: {
        "message_ar": "الخدمة غير متاحة حالياً.",
        "action": "ip_or_merchant_not_defined",
    },
    -103: {
        "message_ar": "تعذر إتمام العملية، يرجى التواصل مع الدعم الفني.",
        "action": "merchant_credit_error_refund_due",
    },
    -104: {
        "message_ar": "انتهت صلاحية رمز التحقق.",
        "action": "expired_otp",
    },
    -105: {
        "message_ar": "الحساب غير نشط.",
        "action": "inactive_account",
    },
    -170: {
        "message_ar": "تعذر الدفع بهذا الرقم حالياً.",
        "action": "test_phase_restricted_gsm",
    },
    -500: {
        "message_ar": "تعذر إتمام العملية، يرجى المحاولة مجدداً.",
        "action": "invalid_token",
    },
}


class SyriatelCashError(Exception):
    """Structured exception carrying Syriatel `errorCode`, `errorDesc`, safe Arabic customer message, and admin detail."""

    def __init__(
        self,
        message: str,
        error_code: Optional[int] = None,
        error_desc: str = "",
        action: str = "error",
        raw_response: Optional[dict] = None,
        source: str = "syriatel",
        local_code: Optional[str] = None,
        admin_detail: str = "",
    ):
        super().__init__(message)
        self.error_code = error_code
        self.error_desc = error_desc
        self.action = action
        self.raw_response = raw_response or {}
        self.source = source
        self.local_code = local_code
        self.admin_detail = admin_detail or message

    @property
    def admin_message(self) -> str:
        parts = [self.admin_detail or str(self)]
        if self.error_code is not None:
            parts.append(f"errorCode={self.error_code}")
        if self.error_desc:
            parts.append(f"errorDesc={self.error_desc}")
        if self.local_code:
            parts.append(f"local={self.local_code}")
        return " | ".join(parts)

    @classmethod
    def local(
        cls,
        local_code: str,
        message: str,
        action: str = "local_validation",
        raw_response: Optional[dict] = None,
        admin_detail: str = "",
    ) -> "SyriatelCashError":
        return cls(
            message=message,
            error_code=None,
            error_desc="",
            action=action,
            raw_response=raw_response,
            source="local",
            local_code=local_code,
            admin_detail=admin_detail or message,
        )

    @classmethod
    def from_response(
        cls,
        error_code: int,
        error_desc: str = "",
        method_name: str = "",
        raw_response: Optional[dict] = None,
    ) -> "SyriatelCashError":
        spec = SYRIATEL_ERROR_CATALOG.get(error_code)
        clean_desc = str(error_desc or "").strip()
        admin_detail = f"{method_name}: {clean_desc}" if (method_name and clean_desc) else (clean_desc or "")

        # Method-specific disambiguation (customer-safe Arabic; full detail kept in admin_detail)
        if method_name == "getToken" and error_code in (-100, -101, -102):
            msg = "خدمة الدفع عبر سيريتل كاش غير متاحة مؤقتاً، يرجى المحاولة لاحقاً أو اختيار وسيلة دفع أخرى."
            action = "auth_general_error"
            admin_detail = "فشل المصادقة مع سيريتل كاش (تحقق من اسم المستخدم وكلمة المرور وعنوان IP المعتمد)."
        elif method_name == "paymentRequest" and error_code == -98:
            msg = "انتهت صلاحية العملية، يرجى بدء عملية دفع جديدة."
            action = "expired_transaction"
        elif method_name == "paymentConfirmation" and error_code == -98:
            msg = "انتهت صلاحية العملية، يرجى بدء عملية دفع جديدة."
            action = "expired_transaction"
        elif spec:
            msg = spec["message_ar"]
            action = spec["action"]
        else:
            msg = "تعذر إتمام العملية عبر سيريتل كاش حالياً، يرجى المحاولة لاحقاً."
            action = "remote_error" if clean_desc else "unknown_error"

        return cls(
            message=msg,
            error_code=error_code,
            error_desc=clean_desc,
            action=action,
            raw_response=raw_response,
            source="syriatel",
            admin_detail=admin_detail or msg,
        )


# ══════════════════════════════════════════════════════════════════════════════
# 2. SYRIATEL MSISDN, AMOUNT & TRANSACTION ID VALIDATORS
# ══════════════════════════════════════════════════════════════════════════════

_ARABIC_DIGITS_MAP = str.maketrans("٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹", "01234567890123456789")


def normalize_digits(value: Any) -> str:
    return "".join(ch for ch in str(value or "").translate(_ARABIC_DIGITS_MAP) if ch.isascii() and ch.isdigit())


def validate_and_format_syriatel_msisdn(raw_phone: str, merchant_msisdn_reference: str = "", msisdn_format: str = "auto") -> Tuple[str, str]:
    """
    Validates a customer Syriatel mobile number (093, 098, 099) and formats it cleanly.
    Returns:
        (formatted_api_msisdn, local_10_digit_phone)
    """
    raw_str = str(raw_phone or "").translate(_ARABIC_DIGITS_MAP).strip()
    digits = "".join(ch for ch in raw_str if ch.isascii() and ch.isdigit())
    if not digits:
        raise SyriatelCashError.local(
            "SYR-1001",
            "يرجى إدخال رقم موبايل سيريتل مكون من 10 أرقام (يبدأ بـ 093 أو 098 أو 099).",
            action="invalid_customer_msisdn",
        )

    if digits.startswith("00963") and len(digits) == 14:
        local_10 = "0" + digits[5:]
    elif digits.startswith("963") and len(digits) == 12:
        local_10 = "0" + digits[3:]
    elif digits.startswith("9") and len(digits) == 9:
        local_10 = "0" + digits
    else:
        local_10 = digits

    if len(local_10) != 10 or not local_10.startswith(SYRIATEL_GSM_LOCAL_PREFIXES):
        raise SyriatelCashError.local(
            "SYR-1001",
            "يرجى إدخال رقم سيريتل صحيح مكون من 10 أرقام ويبدأ بـ 093 أو 098 أو 099.",
            action="invalid_customer_msisdn",
        )

    ref_digits = normalize_digits(merchant_msisdn_reference)
    fmt = (msisdn_format or "auto").strip().lower()
    if fmt == "intl_963" or (fmt == "auto" and ref_digits.startswith("963") and len(ref_digits) == 12):
        api_msisdn = "963" + local_10[1:]
    elif fmt == "intl_00963" or (fmt == "auto" and ref_digits.startswith("00963") and len(ref_digits) == 14):
        api_msisdn = "00963" + local_10[1:]
    else:
        api_msisdn = local_10

    return api_msisdn, local_10


def format_syriatel_amount(amount_value: Any) -> str:
    """
    Validates and formats `amount` strictly per Syriatel `paymentRequest` specification (Error -3):
    'invalid amount (the amount is negative or it contains comma, symbols or characters)'
    Returns a clean positive integer string of ASCII digits (e.g. '25000').
    """
    if amount_value is None:
        raise SyriatelCashError.local("SYR-1002", "المبلغ المطلوب فارغ.", action="invalid_amount")

    raw_str = str(amount_value).translate(_ARABIC_DIGITS_MAP).strip()
    if not raw_str:
        raise SyriatelCashError.local("SYR-1002", "المبلغ المطلوب فارغ.", action="invalid_amount")

    # Reject negative values, commas, currency symbols, or letters explicitly if passed as raw string
    if isinstance(amount_value, str):
        if "," in raw_str or "-" in raw_str or any(not (c.isdigit() or c == ".") for c in raw_str):
            raise SyriatelCashError.from_response(-3, method_name="paymentRequest")

    try:
        dec = Decimal(raw_str)
    except Exception as exc:
        raise SyriatelCashError.from_response(-3, method_name="paymentRequest") from exc

    if dec <= Decimal("0") or dec != dec.to_integral_value():
        # If Decimal has fractional zeros like Decimal("15000.00"), dec == dec.to_integral_value() is True!
        if dec <= Decimal("0"):
            raise SyriatelCashError.from_response(-3, method_name="paymentRequest")
        int_amount = int(dec.quantize(Decimal("1")))
    else:
        int_amount = int(dec)

    if int_amount <= 0:
        raise SyriatelCashError.from_response(-3, method_name="paymentRequest")

    clean_digits = str(int_amount)
    if not clean_digits.isdigit():
        raise SyriatelCashError.from_response(-3, method_name="paymentRequest")
    return clean_digits


def generate_syriatel_transaction_id() -> str:
    """Generates a unique numeric/alphanumeric transactionID safe for Syriatel Cash APIs."""
    ts_ms = int(time.time() * 1000)
    rand_part = random.randint(1000, 9999)
    return f"{ts_ms}{rand_part}"


# ══════════════════════════════════════════════════════════════════════════════
# 3. SYRIATEL CASH API CLIENT
# ══════════════════════════════════════════════════════════════════════════════

class SyriatelCashClient:
    """
    Official HTTP POST JSON client for Syriatel Cash External Party APIs:
    - `getToken`
    - `paymentRequest`
    - `paymentConfirmation`
    - `resendOTP`
    """

    METHOD_GET_TOKEN = "getToken"
    METHOD_PAYMENT_REQUEST = "paymentRequest"
    METHOD_PAYMENT_CONFIRMATION = "paymentConfirmation"
    METHOD_RESEND_OTP = "resendOTP"

    def __init__(
        self,
        config_obj,
        transport: Optional[Callable[[str, Dict[str, str], bytes], Tuple[int, Dict[str, str], bytes]]] = None,
        timeout: int | Tuple[int, int] = (10, 45),
    ):
        self.config = config_obj
        self.transport = transport
        self.timeout = timeout

    @classmethod
    def from_integration(cls, integration=None, store=None, transport=None) -> "SyriatelCashClient":
        from apps.payments.models import PaymentGatewayIntegration, SyriatelCashConfig

        gw = integration
        if not gw:
            qs = PaymentGatewayIntegration.all_objects.filter(
                provider=PaymentGatewayIntegration.Provider.SYRIATEL_CASH,
                is_active=True,
            )
            if store:
                gw = qs.filter(store=store).order_by("-updated_at").first() or qs.filter(store__isnull=True).order_by("-updated_at").first()
            else:
                gw = qs.filter(store__isnull=True).order_by("-updated_at").first() or qs.order_by("-updated_at").first()

        target_store = gw.store if gw else store
        merchant_msisdn = (
            (gw.terminal_id if gw and gw.terminal_id else "")
            or getattr(settings, "SYRIATEL_CASH_MERCHANT_MSISDN", "")
            or os.environ.get("SYRIATEL_CASH_MERCHANT_MSISDN", "")
        ).strip()
        username = (
            (gw.api_key if gw and gw.api_key else "")
            or getattr(settings, "SYRIATEL_CASH_USERNAME", "")
            or os.environ.get("SYRIATEL_CASH_USERNAME", "")
        ).strip()
        password = (
            (gw.api_secret if gw and gw.api_secret else "")
            or getattr(settings, "SYRIATEL_CASH_PASSWORD", "")
            or os.environ.get("SYRIATEL_CASH_PASSWORD", "")
        ).strip()
        base_url = normalize_syriatel_base_url(
            (gw.base_url if gw and gw.base_url else "")
            or getattr(settings, "SYRIATEL_CASH_BASE_URL", "")
            or os.environ.get("SYRIATEL_CASH_BASE_URL", SYRIATEL_PROD_BASE_URL)
        )
        extra = (gw.settings if (gw and isinstance(gw.settings, dict)) else {}) or {}

        cfg = None
        if merchant_msisdn:
            cfg = SyriatelCashConfig.objects.filter(store=target_store, merchant_msisdn=merchant_msisdn).first()
        if not cfg:
            cfg = SyriatelCashConfig.objects.filter(store=target_store).order_by("-updated_at").first()

        if not cfg:
            cfg = SyriatelCashConfig.objects.create(
                store=target_store,
                merchant_msisdn=merchant_msisdn,
                username=username,
                password=password,
                base_url=base_url or SYRIATEL_PROD_BASE_URL,
                is_active=bool(gw.is_active) if gw else True,
                extra_settings=extra,
            )
        else:
            changed_fields = []
            if merchant_msisdn and cfg.merchant_msisdn != merchant_msisdn:
                cfg.merchant_msisdn = merchant_msisdn
                changed_fields.append("merchant_msisdn")
            if username and cfg.username != username:
                cfg.username = username
                cfg.cached_token = ""
                cfg.token_expires_at = None
                changed_fields.extend(["username", "cached_token", "token_expires_at"])
            if password and cfg.password != password:
                cfg.password = password
                cfg.cached_token = ""
                cfg.token_expires_at = None
                changed_fields.extend(["password", "cached_token", "token_expires_at"])
            if base_url and cfg.base_url != base_url:
                cfg.base_url = base_url
                cfg.cached_token = ""
                cfg.token_expires_at = None
                changed_fields.extend(["base_url", "cached_token", "token_expires_at"])
            if extra and cfg.extra_settings != extra:
                merged = dict(cfg.extra_settings or {})
                merged.update(extra)
                cfg.extra_settings = merged
                changed_fields.append("extra_settings")
            if changed_fields:
                cfg.save(update_fields=list(dict.fromkeys(changed_fields + ["updated_at"])))

        return cls(cfg, transport=transport)

    # ── Endpoint & Transport Helpers ──────────────────────────────────────────

    def _resolve_endpoint_url(self, method_name: str) -> str:
        extra = self.config.extra_settings if isinstance(self.config.extra_settings, dict) else {}
        custom_endpoints = extra.get("endpoints") if isinstance(extra.get("endpoints"), dict) else {}
        if method_name in custom_endpoints and str(custom_endpoints[method_name]).strip():
            ep = str(custom_endpoints[method_name]).strip()
            if ep.startswith(("http://", "https://")):
                return ep
            return f"{(self.config.base_url or '').rstrip('/')}/{ep.lstrip('/')}"

        base = normalize_syriatel_base_url(self.config.base_url or SYRIATEL_STAGE_BASE_URL)
        if base.endswith(f"/{method_name}"):
            return base
        return f"{base}/{method_name}"

    @property
    def proxy_url(self) -> str:
        extra = self.config.extra_settings if isinstance(self.config.extra_settings, dict) else {}
        return str(
            extra.get("proxy_url")
            or getattr(settings, "SYRIATEL_CASH_PROXY_URL", "")
            or os.environ.get("SYRIATEL_CASH_PROXY_URL", "")
        ).strip()

    @property
    def verify_ssl(self) -> bool:
        extra = self.config.extra_settings if isinstance(self.config.extra_settings, dict) else {}
        if "verify_ssl" in extra:
            return bool(extra["verify_ssl"])
        env_v = os.environ.get("SYRIATEL_CASH_VERIFY_SSL", "true").strip().lower()
        return env_v not in ("0", "false", "no", "off")

    @staticmethod
    def _sanitize_payload(payload: Dict[str, Any]) -> Dict[str, Any]:
        sanitized = dict(payload or {})
        for secret_key in ("password", "token", "OTP"):
            if secret_key in sanitized and sanitized[secret_key] is not None:
                raw_val = str(sanitized[secret_key])
                if secret_key == "OTP":
                    sanitized[secret_key] = f"***(len={len(raw_val)})"
                elif len(raw_val) > 4:
                    sanitized[secret_key] = f"{raw_val[:3]}***(len={len(raw_val)})"
                else:
                    sanitized[secret_key] = f"***(len={len(raw_val)})"
        return sanitized

    def _token_cache_key(self) -> str:
        ident = f"{self.config.base_url}:{self.config.username}:{self.config.merchant_msisdn}"
        digest = hashlib.sha256(ident.encode("utf-8")).hexdigest()[:20]
        return f"syriatel_cash_token_{digest}"

    def invalidate_token(self) -> None:
        cache.delete(self._token_cache_key())
        self.config.cached_token = ""
        self.config.token_expires_at = None
        if self.config.pk:
            self.config.save(update_fields=["cached_token", "token_expires_at", "updated_at"])

    def _post_json(
        self,
        method_name: str,
        payload: Dict[str, Any],
        transaction_record=None,
        is_retry: bool = False,
        retry_params_to_persist: Optional[Dict[str, Any]] = None,
    ) -> Dict[str, Any]:
        from apps.payments.models import SyriatelCashApiLog

        url = self._resolve_endpoint_url(method_name)
        headers = {
            "Content-Type": "application/json",
            "Accept": "application/json",
            "User-Agent": "Mozilla/5.0",
        }
        body_bytes = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
        tx_id_str = str(payload.get("transactionID") or (transaction_record.transaction_id if transaction_record else "") or "")
        merchant_str = str(payload.get("merchantMSISDN") or self.config.merchant_msisdn or "")

        start_ts = time.time()
        try:
            if self.transport is not None:
                status_code, resp_headers, resp_bytes = self.transport(url, headers, body_bytes)
            else:
                proxies = {"http": self.proxy_url, "https": self.proxy_url} if self.proxy_url else None
                http_resp = requests.post(
                    url,
                    data=body_bytes,
                    headers=headers,
                    proxies=proxies,
                    verify=self.verify_ssl,
                    timeout=self.timeout,
                )
                status_code = http_resp.status_code
                resp_bytes = http_resp.content

            # Treat gateway proxy drops (502, 503, 504 with non-JSON body) as undelivered HTTP response
            resp_data = None
            if resp_bytes:
                try:
                    resp_data = json.loads(resp_bytes.decode("utf-8-sig"))
                except Exception:
                    resp_data = None

            if resp_data is None or not isinstance(resp_data, dict):
                if status_code in (408, 502, 503, 504, 520, 522, 524) or not resp_bytes:
                    raise requests.ConnectionError(f"HTTP {status_code}: response not delivered or invalid gateway response")
                duration_ms = int((time.time() - start_ts) * 1000)
                sanitized_req = self._sanitize_payload(payload)
                sanitized_req["_url"] = url
                SyriatelCashApiLog.objects.create(
                    method_name=method_name,
                    transaction_id=tx_id_str,
                    merchant_msisdn=merchant_str,
                    request_payload_sanitized=sanitized_req,
                    response_status_code=status_code,
                    response_error_code=None,
                    response_error_desc=f"Invalid JSON response (HTTP {status_code}) from {url}: {resp_bytes[:180].decode('utf-8', errors='replace')}",
                    response_payload_sanitized={"raw_preview": resp_bytes[:300].decode("utf-8", errors="replace")},
                    is_retry=is_retry,
                    http_delivered=False,
                    is_success=False,
                    duration_ms=duration_ms,
                )
                raise SyriatelCashError.local(
                    "SYR-1009",
                    "تعذر إتمام العملية عبر سيريتل كاش حالياً، يرجى المحاولة لاحقاً.",
                    action="invalid_json_response",
                    admin_detail=f"استجابة غير صالحة (HTTP {status_code}) من {url}",
                )

        except (
            requests.Timeout,
            requests.ConnectionError,
            requests.exceptions.ChunkedEncodingError,
            TimeoutError,
            ConnectionError,
        ) as net_exc:
            duration_ms = int((time.time() - start_ts) * 1000)
            sanitized_req = self._sanitize_payload(payload)
            sanitized_req["_url"] = url
            SyriatelCashApiLog.objects.create(
                method_name=method_name,
                transaction_id=tx_id_str,
                merchant_msisdn=merchant_str,
                request_payload_sanitized=sanitized_req,
                response_status_code=0,
                response_error_code=None,
                response_error_desc=f"[{type(net_exc).__name__}] {url} -> {net_exc}",
                response_payload_sanitized={},
                is_retry=is_retry,
                http_delivered=False,
                is_success=False,
                duration_ms=duration_ms,
            )
            retry_scheduled = False
            if transaction_record is not None and method_name in (
                self.METHOD_PAYMENT_REQUEST,
                self.METHOD_PAYMENT_CONFIRMATION,
                self.METHOD_RESEND_OTP,
            ):
                self._schedule_connection_drop_retry(
                    transaction_record=transaction_record,
                    method_name=method_name,
                    params_without_token=retry_params_to_persist or {k: v for k, v in payload.items() if k != "token"},
                    is_already_retry=is_retry,
                )
                retry_scheduled = True

            if retry_scheduled:
                raise SyriatelCashError.local(
                    "SYR-1010",
                    "جاري التحقق من حالة العملية، يرجى الانتظار قليلاً أو المحاولة مجدداً بعد قليل.",
                    action="connection_drop_retry_scheduled",
                    admin_detail=f"انقطاع اتصال مع {url} أثناء {method_name} (تم جدولة إعادة المحاولة): {net_exc}",
                ) from net_exc

            raise SyriatelCashError.local(
                "SYR-1011",
                "خدمة سيريتل كاش غير متاحة مؤقتاً حالياً، يرجى المحاولة لاحقاً أو اختيار وسيلة دفع أخرى.",
                action="gateway_unavailable",
                admin_detail=f"تعذر الاتصال بخادم سيريتل كاش ({url}) أثناء {method_name}: {net_exc}",
            ) from net_exc

        duration_ms = int((time.time() - start_ts) * 1000)
        raw_err_code = resp_data.get("errorCode")
        try:
            err_code = int(raw_err_code) if raw_err_code is not None else -100
        except (TypeError, ValueError):
            err_code = -100
        err_desc = str(resp_data.get("errorDesc") or "").strip()
        is_ok = (err_code == 0)

        SyriatelCashApiLog.objects.create(
            method_name=method_name,
            transaction_id=tx_id_str,
            merchant_msisdn=merchant_str,
            request_payload_sanitized=self._sanitize_payload(payload),
            response_status_code=status_code,
            response_error_code=err_code,
            response_error_desc=err_desc,
            response_payload_sanitized=self._sanitize_payload(resp_data),
            is_retry=is_retry,
            http_delivered=True,
            is_success=is_ok,
            duration_ms=duration_ms,
        )
        return resp_data

    def _schedule_connection_drop_retry(
        self,
        transaction_record,
        method_name: str,
        params_without_token: Dict[str, Any],
        is_already_retry: bool = False,
    ) -> None:
        """
        Implements Syriatel PDF Page 5 Note:
        'If the HTTP response is not delivered to the caller (for example due to connection problem
        while the response is being sent), then the caller should retry sending the request with the
        same transaction ID and same parameters once every 2 minutes and the retry duration should be
        within the OTP validity period starting from the time of first sent payment request.'
        """
        now = timezone.now()
        if not transaction_record.first_request_sent_at:
            transaction_record.first_request_sent_at = now
        if not transaction_record.otp_expires_at:
            transaction_record.otp_expires_at = transaction_record.first_request_sent_at + timedelta(seconds=SYRIATEL_OTP_VALIDITY_SECONDS)

        window_end = transaction_record.first_request_sent_at + timedelta(seconds=SYRIATEL_OTP_VALIDITY_SECONDS)
        next_at = now + timedelta(seconds=SYRIATEL_RETRY_INTERVAL_SECONDS)

        if now >= window_end:
            transaction_record.delivery_uncertain = False
            transaction_record.pending_retry_method = ""
            transaction_record.pending_retry_params = {}
            transaction_record.next_retry_at = None
            if transaction_record.status not in (transaction_record.Status.PAID, transaction_record.Status.CANCELLED):
                transaction_record.status = transaction_record.Status.EXPIRED
            transaction_record.save()
            return

        transaction_record.delivery_uncertain = True
        transaction_record.pending_retry_method = method_name
        transaction_record.pending_retry_params = dict(params_without_token)
        if is_already_retry:
            transaction_record.retry_count = int(transaction_record.retry_count or 0) + 1
            transaction_record.last_retry_at = now
        transaction_record.next_retry_at = next_at if next_at <= window_end else window_end
        transaction_record.save()

        # Schedule asynchronous Celery retry in 2 minutes (120 seconds)
        try:
            from apps.accounts.tasks import retry_syriatel_cash_transaction_task
            retry_syriatel_cash_transaction_task.apply_async(
                args=[transaction_record.id],
                countdown=SYRIATEL_RETRY_INTERVAL_SECONDS,
            )
        except Exception as exc:
            logger.debug("Celery apply_async skipped for Syriatel retry (will rely on beat/status check): %s", exc)

    # ══════════════════════════════════════════════════════════════════════════
    # STEP 1: Get Token (`getToken`) — Page 2
    # ══════════════════════════════════════════════════════════════════════════

    def get_token(self, force_refresh: bool = False) -> str:
        """
        Calls `getToken` ONLY when no valid 15-minute token exists (or `force_refresh=True`).
        Strictly enforces:
        - Reuse of valid token for 15 minutes without regenerating/expiring active tokens.
        - If `errorCode != 0`, no valid token is accepted.
        """
        from apps.payments.models import SyriatelCashConfig

        username = (self.config.username or "").strip()
        password = (self.config.password or "").strip()
        if not username or not password:
            raise SyriatelCashError.local(
                "SYR-1003",
                "خدمة الدفع عبر سيريتل كاش غير متاحة حالياً، يرجى اختيار وسيلة دفع أخرى.",
                action="missing_credentials",
                admin_detail="بيانات اعتماد التاجر لسيريتل كاش (username / password) غير مهيأة.",
            )

        cache_key = self._token_cache_key()
        if not force_refresh:
            if self.config.pk:
                self.config.refresh_from_db()
            if self.config.has_valid_token:
                return self.config.cached_token
            cached_mem = cache.get(cache_key)
            if cached_mem and isinstance(cached_mem, str):
                return cached_mem

        # Lock config row in DB if persisted so concurrent workers don't call getToken twice
        # and expire each other's token!
        if self.config.pk:
            with transaction.atomic():
                locked_cfg = SyriatelCashConfig.objects.select_for_update().get(pk=self.config.pk)
                if not force_refresh and locked_cfg.has_valid_token:
                    self.config = locked_cfg
                    return locked_cfg.cached_token

                resp = self._post_json(
                    self.METHOD_GET_TOKEN,
                    {
                        "username": username,
                        "password": password,
                    },
                )
                raw_code = resp.get("errorCode")
                err_code = int(raw_code) if raw_code is not None else -100
                err_desc = str(resp.get("errorDesc") or "").strip()
                token_str = str(resp.get("token") or "").strip()

                # PDF Page 2: "If the output errorCode of this procedure is not 0 then there is no valid output token."
                if err_code != 0 or not token_str:
                    locked_cfg.cached_token = ""
                    locked_cfg.token_expires_at = None
                    locked_cfg.save(update_fields=["cached_token", "token_expires_at", "updated_at"])
                    cache.delete(cache_key)
                    raise SyriatelCashError.from_response(
                        error_code=err_code if err_code != 0 else -100,
                        error_desc=err_desc or "Empty token returned",
                        method_name=self.METHOD_GET_TOKEN,
                        raw_response=resp,
                    )

                now = timezone.now()
                expires_at = now + timedelta(seconds=SYRIATEL_TOKEN_VALIDITY_SECONDS)
                locked_cfg.cached_token = token_str
                locked_cfg.token_generated_at = now
                locked_cfg.token_expires_at = expires_at
                locked_cfg.save(update_fields=["cached_token", "token_generated_at", "token_expires_at", "updated_at"])
                self.config = locked_cfg
                cache.set(
                    cache_key,
                    token_str,
                    timeout=SYRIATEL_TOKEN_VALIDITY_SECONDS - SYRIATEL_TOKEN_SAFETY_BUFFER_SECONDS,
                )
                return token_str

        # Unsaved in-memory config fallback
        resp = self._post_json(self.METHOD_GET_TOKEN, {"username": username, "password": password})
        raw_code = resp.get("errorCode")
        err_code = int(raw_code) if raw_code is not None else -100
        err_desc = str(resp.get("errorDesc") or "").strip()
        token_str = str(resp.get("token") or "").strip()
        if err_code != 0 or not token_str:
            raise SyriatelCashError.from_response(
                error_code=err_code if err_code != 0 else -100,
                error_desc=err_desc,
                method_name=self.METHOD_GET_TOKEN,
                raw_response=resp,
            )
        now = timezone.now()
        self.config.cached_token = token_str
        self.config.token_generated_at = now
        self.config.token_expires_at = now + timedelta(seconds=SYRIATEL_TOKEN_VALIDITY_SECONDS)
        return token_str

    def _call_authenticated_api(
        self,
        method_name: str,
        params_without_token: Dict[str, Any],
        transaction_record=None,
        is_retry: bool = False,
    ) -> Dict[str, Any]:
        """
        Attaches the valid 15-minute `token` to `params_without_token`, calls `_post_json`,
        and if Syriatel returns `-500` ("the token is invalid"), refreshes the token once via
        `getToken` and retries with the exact same parameters and `transactionID`.
        """
        token = self.get_token(force_refresh=False)
        full_payload = dict(params_without_token)
        full_payload["token"] = token

        resp = self._post_json(
            method_name=method_name,
            payload=full_payload,
            transaction_record=transaction_record,
            is_retry=is_retry,
            retry_params_to_persist=params_without_token,
        )
        raw_code = resp.get("errorCode")
        err_code = int(raw_code) if raw_code is not None else -100

        if err_code == -500:
            self.invalidate_token()
            fresh_token = self.get_token(force_refresh=True)
            full_payload["token"] = fresh_token
            resp = self._post_json(
                method_name=method_name,
                payload=full_payload,
                transaction_record=transaction_record,
                is_retry=is_retry,
                retry_params_to_persist=params_without_token,
            )
        return resp

    # ══════════════════════════════════════════════════════════════════════════
    # LOCAL TRANSACTION CREATION (For Checkout Redirect Page)
    # ══════════════════════════════════════════════════════════════════════════

    def create_checkout_transaction(
        self,
        amount_syp: int | Decimal | str,
        user=None,
        order=None,
        deposit=None,
        ttl_minutes: int = 10,
        transaction_id: Optional[str] = None,
    ):
        """
        Creates a local `SyriatelCashTransaction` ready for Step 2 (`paymentRequest`) on the checkout page.
        """
        from apps.payments.models import SyriatelCashTransaction

        clean_amount_str = format_syriatel_amount(amount_syp)
        clean_amount_int = int(clean_amount_str)
        check_syriatel_daily_limit(user, clean_amount_int)

        merchant_msisdn = normalize_digits(self.config.merchant_msisdn)
        if not merchant_msisdn:
            raise SyriatelCashError.local(
                "SYR-1004",
                "خدمة الدفع عبر سيريتل كاش غير متاحة حالياً، يرجى اختيار وسيلة دفع أخرى.",
                action="merchant_not_configured",
                admin_detail="رقم حساب التاجر (merchantMSISDN) غير مضبوط في إعدادات بوابة سيريتل كاش.",
            )

        tx_id = str(transaction_id or generate_syriatel_transaction_id()).strip()
        rec = SyriatelCashTransaction.objects.create(
            config=self.config,
            transaction_id=tx_id,
            user=user,
            order=order,
            deposit=deposit,
            merchant_msisdn=merchant_msisdn,
            amount=clean_amount_int,
            currency_code="SYP",
            ttl_seconds=max(60, int(ttl_minutes) * 60),
            status=SyriatelCashTransaction.Status.CREATED,
        )
        return rec

    # ══════════════════════════════════════════════════════════════════════════
    # STEP 2: Payment Request (`paymentRequest`) — Page 3
    # ══════════════════════════════════════════════════════════════════════════

    def payment_request(
        self,
        transaction_record,
        customer_msisdn: str,
        is_retry: bool = False,
    ) -> Dict[str, Any]:
        """
        Calls `paymentRequest` with exact parameters from Page 3:
        - `customerMSISDN`
        - `merchantMSISDN`
        - `amount`
        - `transactionID`
        - `token`
        Triggers Syriatel SMS containing the 10-minute OTP, payment amount + fee, and merchant name.
        """
        from apps.payments.models import SyriatelCashTransaction

        if transaction_record.status == SyriatelCashTransaction.Status.PAID:
            raise SyriatelCashError.local("SYR-1005", "هذه العملية مدفوعة ومؤكدة مسبقاً.", action="already_paid")
        if transaction_record.status == SyriatelCashTransaction.Status.CANCELLED:
            raise SyriatelCashError.local("SYR-1006", "تم إلغاء هذه العملية مسبقاً.", action="cancelled")

        merchant_msisdn = normalize_digits(transaction_record.merchant_msisdn or self.config.merchant_msisdn)
        if not merchant_msisdn:
            raise SyriatelCashError.from_response(-99, method_name=self.METHOD_PAYMENT_REQUEST)

        extra = self.config.extra_settings if isinstance(self.config.extra_settings, dict) else {}
        msisdn_fmt = str(extra.get("msisdn_format") or "auto")
        formatted_customer_msisdn, _ = validate_and_format_syriatel_msisdn(
            customer_msisdn,
            merchant_msisdn_reference=merchant_msisdn,
            msisdn_format=msisdn_fmt,
        )
        clean_amount_str = format_syriatel_amount(transaction_record.amount)
        if not is_retry:
            check_syriatel_daily_limit(transaction_record.user, int(clean_amount_str))

        # If customer changed phone number after a previous paymentRequest on a fresh attempt (not a network retry),
        # Syriatel rejects reusing the same transactionID with different parameters (-101).
        # Therefore, rotate transactionID ONLY if a previous paymentRequest had different customerMSISDN and was NOT paid!
        if (
            not is_retry
            and transaction_record.first_request_sent_at is not None
            and transaction_record.customer_msisdn
            and transaction_record.customer_msisdn != formatted_customer_msisdn
            and not transaction_record.delivery_uncertain
        ):
            new_tx_id = generate_syriatel_transaction_id()
            transaction_record.transaction_id = new_tx_id
            transaction_record.first_request_sent_at = None
            transaction_record.otp_expires_at = None
            transaction_record.otp_attempts = 0
            transaction_record.invalid_otp_hashes = []
            transaction_record.resend_count = 0
            if transaction_record.deposit:
                transaction_record.deposit.gateway_payment_id = new_tx_id
                if isinstance(transaction_record.deposit.metadata, dict):
                    transaction_record.deposit.metadata["syriatel_transaction_id"] = new_tx_id
                transaction_record.deposit.save(update_fields=["gateway_payment_id", "metadata"])
            if transaction_record.order and isinstance(transaction_record.order.metadata, dict):
                transaction_record.order.metadata["gateway_payment_id"] = new_tx_id
                transaction_record.order.metadata["syriatel_transaction_id"] = new_tx_id
                transaction_record.order.save(update_fields=["metadata"])

        transaction_record.customer_msisdn = formatted_customer_msisdn
        transaction_record.merchant_msisdn = merchant_msisdn
        now = timezone.now()
        if not transaction_record.first_request_sent_at:
            transaction_record.first_request_sent_at = now
            transaction_record.otp_expires_at = now + timedelta(seconds=SYRIATEL_OTP_VALIDITY_SECONDS)
        transaction_record.save(
            update_fields=[
                "transaction_id",
                "customer_msisdn",
                "merchant_msisdn",
                "first_request_sent_at",
                "otp_expires_at",
                "otp_attempts",
                "invalid_otp_hashes",
                "resend_count",
                "updated_at",
            ]
        )

        params = {
            "customerMSISDN": formatted_customer_msisdn,
            "merchantMSISDN": merchant_msisdn,
            "amount": clean_amount_str,
            "transactionID": str(transaction_record.transaction_id),
        }

        resp = self._call_authenticated_api(
            method_name=self.METHOD_PAYMENT_REQUEST,
            params_without_token=params,
            transaction_record=transaction_record,
            is_retry=is_retry,
        )

        err_code = int(resp.get("errorCode")) if resp.get("errorCode") is not None else -100
        err_desc = str(resp.get("errorDesc") or "").strip()

        transaction_record.last_error_code = err_code
        transaction_record.last_error_desc = err_desc
        transaction_record.raw_request_response = resp
        transaction_record.delivery_uncertain = False
        transaction_record.pending_retry_method = ""
        transaction_record.pending_retry_params = {}
        transaction_record.next_retry_at = None

        if err_code != 0:
            if err_code == -98:
                transaction_record.status = SyriatelCashTransaction.Status.EXPIRED
            transaction_record.save()
            raise SyriatelCashError.from_response(
                error_code=err_code,
                error_desc=err_desc,
                method_name=self.METHOD_PAYMENT_REQUEST,
                raw_response=resp,
            )

        transaction_record.status = SyriatelCashTransaction.Status.OTP_SENT
        if not transaction_record.otp_expires_at:
            transaction_record.otp_expires_at = timezone.now() + timedelta(seconds=SYRIATEL_OTP_VALIDITY_SECONDS)
        transaction_record.save()
        return resp

    # ══════════════════════════════════════════════════════════════════════════
    # STEP 3: Payment Confirmation (`paymentConfirmation`) — Page 4
    # ══════════════════════════════════════════════════════════════════════════

    def payment_confirmation(
        self,
        transaction_record,
        otp_code: str,
        is_retry: bool = False,
    ) -> Tuple[Any, Dict[str, Any]]:
        """
        Calls `paymentConfirmation` with exact parameters from Page 4:
        - `OTP` (exact uppercase key)
        - `merchantMSISDN`
        - `transactionID`
        - `token`
        """
        from apps.payments.models import SyriatelCashTransaction

        if transaction_record.status == SyriatelCashTransaction.Status.PAID:
            return transaction_record, {"errorCode": 0, "errorDesc": "Success"}
        if transaction_record.status == SyriatelCashTransaction.Status.CANCELLED:
            raise SyriatelCashError.local("SYR-1006", "تم إلغاء هذه العملية مسبقاً.", action="cancelled")

        clean_otp = "".join(
            ch for ch in str(otp_code or "").translate(_ARABIC_DIGITS_MAP).strip() if ch.isascii() and ch.isdigit()
        )
        if len(clean_otp) < 4 or len(clean_otp) > 8:
            raise SyriatelCashError.local("SYR-1007", "يرجى إدخال رمز التحقق الصحيح المكون من 4 إلى 6 أرقام.", action="invalid_otp")

        # Check 10-minute OTP validity window locally if not already confirmed
        if (
            not is_retry
            and transaction_record.otp_expires_at
            and timezone.now() > transaction_record.otp_expires_at
        ):
            transaction_record.status = SyriatelCashTransaction.Status.EXPIRED
            transaction_record.last_error_code = -104
            transaction_record.last_error_desc = "Expired OTP"
            transaction_record.save(update_fields=["status", "last_error_code", "last_error_desc", "updated_at"])
            raise SyriatelCashError.from_response(-104, "Expired OTP", method_name=self.METHOD_PAYMENT_CONFIRMATION)

        merchant_msisdn = normalize_digits(transaction_record.merchant_msisdn or self.config.merchant_msisdn)
        params = {
            "OTP": clean_otp,
            "merchantMSISDN": merchant_msisdn,
            "transactionID": str(transaction_record.transaction_id),
        }

        resp = self._call_authenticated_api(
            method_name=self.METHOD_PAYMENT_CONFIRMATION,
            params_without_token=params,
            transaction_record=transaction_record,
            is_retry=is_retry,
        )

        err_code = int(resp.get("errorCode")) if resp.get("errorCode") is not None else -100
        err_desc = str(resp.get("errorDesc") or "").strip()

        transaction_record.last_error_code = err_code
        transaction_record.last_error_desc = err_desc
        transaction_record.raw_confirm_response = resp
        transaction_record.delivery_uncertain = False
        transaction_record.pending_retry_method = ""
        transaction_record.pending_retry_params = {}
        transaction_record.next_retry_at = None

        if err_code != 0:
            if err_code == -96:
                otp_hash = hashlib.sha256(clean_otp.encode("utf-8")).hexdigest()[:16]
                hashes = list(transaction_record.invalid_otp_hashes or [])
                if otp_hash not in hashes:
                    hashes.append(otp_hash)
                    transaction_record.invalid_otp_hashes = hashes
                transaction_record.otp_attempts = max(int(transaction_record.otp_attempts or 0) + 1, len(hashes))
                if len(hashes) >= SYRIATEL_MAX_INVALID_OTP_TRIES:
                    transaction_record.status = SyriatelCashTransaction.Status.FAILED
            elif err_code == -95:
                transaction_record.otp_attempts = max(int(transaction_record.otp_attempts or 0), SYRIATEL_MAX_INVALID_OTP_TRIES)
                transaction_record.status = SyriatelCashTransaction.Status.FAILED
            elif err_code in (-98, -104):
                transaction_record.status = SyriatelCashTransaction.Status.EXPIRED
            elif err_code == -103:
                # Critical PDF Page 4 Error -103:
                # "Technical error in adding amount to merchant account. Customer deserves a refund from Syriatel side."
                transaction_record.status = SyriatelCashTransaction.Status.FAILED
                transaction_record.needs_syriatel_refund_review = True
                self._notify_staff_syriatel_103(transaction_record)
            elif err_code in (-6, -8, -13, -17):
                # Customer account/wallet/balance/limit issue
                pass

            transaction_record.save()
            raise SyriatelCashError.from_response(
                error_code=err_code,
                error_desc=err_desc,
                method_name=self.METHOD_PAYMENT_CONFIRMATION,
                raw_response=resp,
            )

        transaction_record.status = SyriatelCashTransaction.Status.PAID
        transaction_record.confirmed_at = timezone.now()
        transaction_record.save()

        self._fulfill_paid_transaction(transaction_record)
        return transaction_record, resp

    # ══════════════════════════════════════════════════════════════════════════
    # STEP 4: Resend OTP (`resendOTP`) — Page 5
    # ══════════════════════════════════════════════════════════════════════════

    def resend_otp(
        self,
        transaction_record,
        is_retry: bool = False,
    ) -> Dict[str, Any]:
        """
        Calls `resendOTP` with exact parameters from Page 5:
        - `merchantMSISDN`
        - `transactionID`
        - `token`
        """
        from apps.payments.models import SyriatelCashTransaction

        if transaction_record.status == SyriatelCashTransaction.Status.PAID:
            raise SyriatelCashError.local("SYR-1005", "هذه العملية مدفوعة ومؤكدة مسبقاً.", action="already_paid")
        if not transaction_record.first_request_sent_at or not transaction_record.customer_msisdn:
            raise SyriatelCashError.local(
                "SYR-1008",
                "يرجى إدخال رقم هاتفك وإرسال رمز التحقق أولاً.",
                action="request_not_sent_yet",
            )

        merchant_msisdn = normalize_digits(transaction_record.merchant_msisdn or self.config.merchant_msisdn)
        params = {
            "merchantMSISDN": merchant_msisdn,
            "transactionID": str(transaction_record.transaction_id),
        }

        resp = self._call_authenticated_api(
            method_name=self.METHOD_RESEND_OTP,
            params_without_token=params,
            transaction_record=transaction_record,
            is_retry=is_retry,
        )

        err_code = int(resp.get("errorCode")) if resp.get("errorCode") is not None else -100
        err_desc = str(resp.get("errorDesc") or "").strip()

        transaction_record.last_error_code = err_code
        transaction_record.last_error_desc = err_desc
        transaction_record.delivery_uncertain = False
        transaction_record.pending_retry_method = ""
        transaction_record.pending_retry_params = {}
        transaction_record.next_retry_at = None

        if err_code != 0:
            if err_code == -97:
                transaction_record.status = SyriatelCashTransaction.Status.EXPIRED
            transaction_record.save()
            raise SyriatelCashError.from_response(
                error_code=err_code,
                error_desc=err_desc,
                method_name=self.METHOD_RESEND_OTP,
                raw_response=resp,
            )

        transaction_record.resend_count = int(transaction_record.resend_count or 0) + 1
        transaction_record.last_resend_at = timezone.now()
        transaction_record.status = SyriatelCashTransaction.Status.OTP_SENT
        transaction_record.save()
        return resp

    # ══════════════════════════════════════════════════════════════════════════
    # 5. SCHEDULED 2-MINUTE RETRY EXECUTOR (Page 5 Note)
    # ══════════════════════════════════════════════════════════════════════════

    def execute_scheduled_retry(self, transaction_record, force_now: bool = False) -> Dict[str, Any]:
        """
        Executes a scheduled 2-minute retry for a transaction whose previous HTTP response
        was not delivered, strictly using the SAME `transactionID` and SAME parameters,
        within the 10-minute OTP validity window starting from `first_request_sent_at`.
        """
        if not transaction_record.delivery_uncertain or not transaction_record.pending_retry_method:
            return {"status": "noop", "reason": "no_pending_retry"}

        if transaction_record.status == transaction_record.Status.PAID:
            transaction_record.delivery_uncertain = False
            transaction_record.pending_retry_method = ""
            transaction_record.pending_retry_params = {}
            transaction_record.next_retry_at = None
            transaction_record.save()
            return {"status": "already_paid"}

        now = timezone.now()
        anchor_time = transaction_record.first_request_sent_at or transaction_record.created_at
        window_end = anchor_time + timedelta(seconds=SYRIATEL_OTP_VALIDITY_SECONDS)

        if now > window_end:
            transaction_record.delivery_uncertain = False
            transaction_record.pending_retry_method = ""
            transaction_record.pending_retry_params = {}
            transaction_record.next_retry_at = None
            if transaction_record.status not in (
                transaction_record.Status.PAID,
                transaction_record.Status.CANCELLED,
            ):
                transaction_record.status = transaction_record.Status.EXPIRED
            transaction_record.save()
            return {"status": "expired_window"}

        if not force_now and transaction_record.next_retry_at and now < transaction_record.next_retry_at:
            return {"status": "waiting_interval", "next_retry_at": transaction_record.next_retry_at.isoformat()}

        method = transaction_record.pending_retry_method
        saved_params = dict(transaction_record.pending_retry_params or {})
        saved_params["transactionID"] = str(transaction_record.transaction_id)

        try:
            if method == self.METHOD_PAYMENT_REQUEST:
                resp = self.payment_request(
                    transaction_record=transaction_record,
                    customer_msisdn=saved_params.get("customerMSISDN") or transaction_record.customer_msisdn,
                    is_retry=True,
                )
                return {"status": "delivered", "method": method, "response": resp}
            elif method == self.METHOD_PAYMENT_CONFIRMATION:
                _, resp = self.payment_confirmation(
                    transaction_record=transaction_record,
                    otp_code=saved_params.get("OTP") or "",
                    is_retry=True,
                )
                return {"status": "delivered", "method": method, "response": resp}
            elif method == self.METHOD_RESEND_OTP:
                resp = self.resend_otp(
                    transaction_record=transaction_record,
                    is_retry=True,
                )
                return {"status": "delivered", "method": method, "response": resp}
        except SyriatelCashError as exc:
            return {
                "status": "retry_pending" if exc.action == "connection_drop_retry_scheduled" else "remote_error",
                "error_code": exc.error_code,
                "message": str(exc),
            }

        return {"status": "noop"}

    # ══════════════════════════════════════════════════════════════════════════
    # 6. ATOMIC ORDER & WALLET DEPOSIT FULFILLMENT
    # ══════════════════════════════════════════════════════════════════════════

    @staticmethod
    def _notify_staff_syriatel_103(record) -> None:
        try:
            from apps.notifications.services import notify_staff
            notify_staff(
                title="تنبيه هام سيريتل كاش (-103): استحقاق استرداد للعميل من طرف سيريتل",
                body=(
                    f"العملية #{record.transaction_id} بمبلغ {record.amount:,} ل.س من الرقم {record.customer_msisdn} "
                    f"أعادت الرمز -103 (فشل إضافة المبلغ لحساب التاجر، والعميل يستحق استرداداً من طرف سيريتل)."
                ),
                action_url="/control/syriatel-cash/",
                category="financial",
            )
        except Exception:
            pass

    def _fulfill_paid_transaction(self, record) -> None:
        """
        Atomically fulfills the associated Order (`finalize_paid_gateway_order`)
        or DepositRequest (`credit_wallet` + `COMPLETED`).
        """
        from apps.notifications.services import notify_user
        from apps.payments.models import DepositRequest
        from apps.wallets.services import credit_wallet, get_or_create_wallet

        status_data = {
            "status": "A",
            "id": str(record.transaction_id),
            "tran_id": str(record.transaction_id),
            "transaction_id": str(record.transaction_id),
            "provider": "syriatel_cash",
            "customer_msisdn": record.customer_msisdn,
            "merchant_msisdn": record.merchant_msisdn,
        }

        # 1. Fulfill Direct Order
        if record.order:
            try:
                from apps.orders.services import finalize_paid_gateway_order
                finalize_paid_gateway_order(record.order, status_data)
            except Exception as ord_exc:
                logger.warning("finalize_paid_gateway_order fallback for Syriatel tx %s: %s", record.transaction_id, ord_exc)
                try:
                    if getattr(record.order, "status", "") not in ("completed", "paid", "processing"):
                        record.order.status = "processing"
                        record.order.save(update_fields=["status"])
                except Exception:
                    pass

        # 2. Credit Wallet & Complete DepositRequest
        if record.deposit:
            try:
                with transaction.atomic():
                    locked_deposit = DepositRequest.all_objects.select_for_update().get(pk=record.deposit.pk)
                    if locked_deposit.status == DepositRequest.Status.COMPLETED:
                        return

                    tx_ref = str(record.transaction_id)
                    locked_deposit.transaction_id = tx_ref
                    locked_deposit.gateway_payment_id = tx_ref
                    if not isinstance(locked_deposit.metadata, dict):
                        locked_deposit.metadata = {}
                    locked_deposit.metadata["syriatel_status_data"] = status_data
                    locked_deposit.metadata["syriatel_transaction_id"] = tx_ref
                    locked_deposit.metadata["syriatel_customer_msisdn"] = record.customer_msisdn
                    locked_deposit.metadata["syriatel_merchant_msisdn"] = record.merchant_msisdn
                    locked_deposit.metadata["syriatel_verified_at"] = timezone.now().isoformat()
                    locked_deposit.metadata["payment_provider"] = "syriatel_cash"

                    locked_deposit.calculate_fees()
                    final_amount = locked_deposit.final_amount

                    wallet = get_or_create_wallet(locked_deposit.user)
                    if locked_deposit.currency.code == wallet.currency.code:
                        wallet_final_amount = final_amount
                    else:
                        base_val = locked_deposit.currency.to_base(final_amount, "deposit")
                        wallet_final_amount = wallet.currency.from_base(base_val, "deposit")

                    if wallet_final_amount > 0:
                        credit_wallet(
                            wallet_id=wallet.id,
                            amount=wallet_final_amount,
                            reference=f"syriatel_cash:{locked_deposit.id}",
                            description="إيداع فوري عبر بوابة سيريتل كاش (Syriatel Cash)",
                            created_by=locked_deposit.user,
                            source="deposit",
                            metadata={
                                "from_syriatel_cash": True,
                                "transaction_id": tx_ref,
                                "customer_msisdn": record.customer_msisdn,
                            },
                        )
                        locked_deposit.final_amount = final_amount
                        locked_deposit.wallet_amount = wallet_final_amount
                        locked_deposit.status = DepositRequest.Status.COMPLETED
                        locked_deposit.is_verified = True
                        locked_deposit.reviewed_at = timezone.now()
                        locked_deposit.save()

                        try:
                            notify_user(
                                user=locked_deposit.user,
                                title="تم تأكيد الإيداع عبر سيريتل كاش",
                                body=f"تم تأكيد دفعتك عبر سيريتل كاش بنجاح وإضافة {wallet_final_amount:,.2f} {wallet.currency.code} إلى محفظتك.",
                                action_url="/dashboard/wallet/",
                                category="financial",
                                priority="high",
                            )
                        except Exception:
                            pass
            except Exception as dep_exc:
                logger.warning("Fulfill paid Syriatel Cash deposit warning: %s", dep_exc)
