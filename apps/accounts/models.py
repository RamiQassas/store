from django.contrib.auth.models import AbstractUser
from django.db import models
from django.utils import timezone
import uuid
from decimal import Decimal

from apps.accounts.managers import UserManager
from apps.common.models import TimeStampedModel
from apps.common.countries import COUNTRIES


class User(AbstractUser):
    class Role(models.TextChoices):
        SUPER_ADMIN = "super_admin", "مدير عام"
        ADMIN = "admin", "مدير"
        MODERATOR = "moderator", "مشرف"
        FINANCE = "finance", "مالية"
        SUPPORT = "support", "دعم"
        EMPLOYEE = "employee", "موظف"
        VERIFIED_MERCHANT = "verified_merchant", "تاجر معتمد"
        SHAMCASH_AUDITOR = "shamcash_auditor", "مدقق شام كاش (ShamCash Auditor)"
        CUSTOMER = "customer", "عميل"

    class Status(models.TextChoices):
        ACTIVE = "active", "نشط"
        SUSPENDED = "suspended", "موقوف مؤقتاً"
        FROZEN = "frozen", "مجمد"
        RESTRICTED = "restricted", "مقيد"
        UNDER_REVIEW = "under_review", "قيد المراجعة"
        BANNED = "banned", "محظور نهائياً"

    class Tier(models.TextChoices):
        CUSTOMER = "customer", "عميل"
        DEALER = "dealer", "تاجر معتمد"
        VIP = "vip", "VIP"
        COST = "cost", "سعر التكلفة"

    username = models.CharField(max_length=150, blank=True)
    email = models.EmailField()
    phone = models.CharField(max_length=32, blank=True, null=True)
    role = models.CharField(max_length=32, choices=Role.choices, default=Role.CUSTOMER)
    store = models.ForeignKey(
        "stores.Store",
        on_delete=models.CASCADE,
        null=True,
        blank=True,
        related_name="users",
        verbose_name="المتجر"
    )
    saas_role = models.ForeignKey(
        "stores.SaaSAdminRole",
        on_delete=models.SET_NULL,
        null=True,
        blank=True,
        related_name="admins",
        verbose_name="الدور الإداري SaaS"
    )
    
    # Tiers
    tier = models.CharField(max_length=20, choices=Tier.choices, default=Tier.CUSTOMER, verbose_name="الفئة")
    
    # Account Status & Moderation
    status = models.CharField(max_length=32, choices=Status.choices, default=Status.ACTIVE, verbose_name="حالة الحساب")
    restriction_withdrawals = models.BooleanField(default=False, verbose_name="تقييد السحب")
    restriction_deposits = models.BooleanField(default=False, verbose_name="تقييد الإيداع")
    restriction_purchases = models.BooleanField(default=False, verbose_name="تقييد الشراء")
    
    suspension_reason = models.TextField(blank=True, verbose_name="سبب الإيقاف (للمستخدم)")
    admin_notes = models.TextField(blank=True, verbose_name="ملاحظات المشرف (داخلية)")
    suspension_expires_at = models.DateTimeField(null=True, blank=True, verbose_name="تاريخ انتهاء الإيقاف")
    is_permanently_suspended = models.BooleanField(default=False, verbose_name="إيقاف نهائي")

    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True)

    public_uuid = models.UUIDField(default=uuid.uuid4, editable=False, unique=True)
    uid = models.CharField(max_length=12, unique=True, null=True, blank=True, verbose_name="المعرف الرقمي (UID)")
    preferred_currency = models.ForeignKey("common.Currency", on_delete=models.SET_NULL, null=True, blank=True, verbose_name="العملة المفضلة")
    preferred_language = models.CharField(max_length=10, default="ar", verbose_name="اللغة المفضلة")
    email_verified = models.BooleanField(default=False)
    last_session_key = models.CharField(max_length=40, null=True, blank=True)
    two_factor_enabled = models.BooleanField(default=False)

    # OTP Security
    otp_exempt = models.BooleanField(default=False, verbose_name="إعفاء من طلب رمز OTP")
    custom_permissions = models.JSONField(default=list, blank=True, verbose_name="صلاحيات مخصصة")
    otp_failed_attempts = models.IntegerField(default=0)
    otp_lockout_until = models.DateTimeField(null=True, blank=True)
    otp_resend_count = models.IntegerField(default=0)

    # TOTP Secret for 2FA Apps
    totp_secret = models.CharField(max_length=32, null=True, blank=True)
    totp_enabled = models.BooleanField(default=False)

    # Protected Security Settings
    security_password = models.CharField(max_length=128, null=True, blank=True, verbose_name="كلمة مرور الحماية")
    security_password_enabled = models.BooleanField(default=False, verbose_name="تفعيل حماية الإعدادات")

    # Security Triggers (User-defined restrictions)
    class SecurityMethod(models.TextChoices):
        NONE = "NONE", "معطل"
        EMAIL = "EMAIL", "البريد الإلكتروني فقط"
        APP = "APP", "تطبيق المصادقة (2FA) فقط"
        BOTH = "BOTH", "البريد الإلكتروني وتطبيق المصادقة معاً"
        SP = "SP", "كلمة مرور الحماية"


    security_login_method = models.CharField(max_length=10, choices=SecurityMethod.choices, default=SecurityMethod.EMAIL)
    security_deposit_method = models.CharField(max_length=10, choices=SecurityMethod.choices, default=SecurityMethod.NONE)
    security_purchase_method = models.CharField(max_length=10, choices=SecurityMethod.choices, default=SecurityMethod.NONE)
    security_withdraw_method = models.CharField(max_length=10, choices=SecurityMethod.choices, default=SecurityMethod.NONE)
    
    show_full_name = models.BooleanField(default=True, verbose_name="عرض الاسم الكامل")

    @property
    def display_name(self):
        full_name = self.get_full_name().strip()
        if full_name:
            return full_name
        uname = (self.username or "").strip()
        if uname and uname != self.email and "@" not in uname:
            return uname
        if uname and "@" not in uname:
            return uname
        # Fallback to username before @ or email handle
        email_val = self.email or uname or ""
        email_parts = email_val.split('@')
        if email_parts and email_parts[0]:
            return email_parts[0]
    @property
    def is_mobile_app(self):
        try:
            latest_evt = self.security_events.filter(event_type="login").order_by("-created_at").first()
            if latest_evt and "RaqamiyatAndroid" in (latest_evt.user_agent or ""):
                return True
        except Exception:
            pass
        try:
            active_sess = self.device_sessions.filter(is_active=True).first()
            if active_sess and "RaqamiyatAndroid" in (active_sess.user_agent or ""):
                return True
        except Exception:
            pass
        return False

    @property
    def platform_badge(self):
        if self.is_mobile_app:
            return {"type": "app", "label": "تطبيق أندرويد", "icon": "fa-mobile-screen-button"}
        return {"type": "browser", "label": "متصفح ويب", "icon": "fa-globe"}

    # Deprecated fields (will keep for migration safety but stop using)
    require_otp_on_login = models.BooleanField(default=True)
    require_otp_on_deposit = models.BooleanField(default=False)
    require_otp_on_purchase = models.BooleanField(default=False)

    # KYC & Limits
    is_kyc_verified = models.BooleanField(default=False, verbose_name="موثق الهوية")
    has_custom_limits = models.BooleanField(default=False, verbose_name="له حدود مخصصة")
    daily_deposit_limit = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("100.00"), verbose_name="حد الإيداع اليومي")
    daily_withdrawal_limit = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("100.00"), verbose_name="حد السحب اليومي")
    custom_p2p_transfer_limit = models.DecimalField(max_digits=14, decimal_places=2, null=True, blank=True, verbose_name="حد تحويل P2P المخصص")
    
    # Per-payment method custom limits for this user
    # Format: {"method_id": {"deposit": 500, "withdraw": 500}}
    custom_payment_limits = models.JSONField(default=dict, blank=True, verbose_name="حدود وسائل الدفع المخصصة")

    # Tracking daily usage
    daily_deposit_usage = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("0.00"))
    daily_withdrawal_usage = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("0.00"))
    last_limit_reset = models.DateTimeField(default=timezone.now)

    # IP and Location tracking
    last_ip = models.GenericIPAddressField(null=True, blank=True, verbose_name="آخر عنوان IP")
    last_country = models.CharField(max_length=100, blank=True, verbose_name="آخر دولة")
    last_city = models.CharField(max_length=100, blank=True, verbose_name="آخر مدينة")

    @property
    def wallet(self):
        from apps.wallets.services import get_or_create_wallet
        return get_or_create_wallet(self)

    USERNAME_FIELD = "email"
    REQUIRED_FIELDS = []
    objects = UserManager()
    all_objects = models.Manager()

    class Meta:
        indexes = [
            models.Index(fields=["email"]),
            models.Index(fields=["role"]),
            models.Index(fields=["status"]),
            models.Index(fields=["tier"]),
        ]
        verbose_name = "مستخدم"
        verbose_name_plural = "المستخدمون"
        constraints = [
            models.UniqueConstraint(
                fields=["email", "store"],
                name="unique_email_per_store",
                condition=models.Q(store__isnull=False)
            ),
            models.UniqueConstraint(
                fields=["email"],
                name="unique_email_main_platform",
                condition=models.Q(store__isnull=True)
            ),
            models.UniqueConstraint(
                fields=["phone", "store"],
                name="unique_phone_per_store",
                condition=models.Q(store__isnull=False)
            ),
            models.UniqueConstraint(
                fields=["phone"],
                name="unique_phone_main_platform",
                condition=models.Q(store__isnull=True)
            ),
        ]

    def __str__(self):
        full_name = self.get_full_name()
        return full_name if full_name else self.email

    def save(self, *args, **kwargs):
        if self.phone is not None and not str(self.phone).strip():
            self.phone = None
        if not self.uid:
            # Generate a unique 8-digit numeric UID
            import random
            while True:
                new_uid = ''.join([str(random.randint(0, 9)) for _ in range(8)])
                if not User.all_objects.filter(uid=new_uid).exists():
                    self.uid = new_uid
                    break
        super().save(*args, **kwargs)

    def reset_daily_limits_if_needed(self):
        """Resets daily usage if the date has changed in Damascus time."""
        now = timezone.localtime(timezone.now())
        last_reset_local = timezone.localtime(self.last_limit_reset)
        if last_reset_local.date() < now.date():
            self.daily_deposit_usage = Decimal("0.00")
            self.daily_withdrawal_usage = Decimal("0.00")
            self.last_limit_reset = now
            self.save(update_fields=["daily_deposit_usage", "daily_withdrawal_usage", "last_limit_reset"])

    def add_deposit_usage(self, amount_in_usd):
        from django.db.models import F
        self.reset_daily_limits_if_needed()
        User.all_objects.filter(pk=self.pk).update(
            daily_deposit_usage=F("daily_deposit_usage") + Decimal(str(amount_in_usd))
        )
        self.refresh_from_db(fields=["daily_deposit_usage"])

    def add_withdrawal_usage(self, amount_in_usd):
        from django.db.models import F
        self.reset_daily_limits_if_needed()
        User.all_objects.filter(pk=self.pk).update(
            daily_withdrawal_usage=F("daily_withdrawal_usage") + Decimal(str(amount_in_usd))
        )
        self.refresh_from_db(fields=["daily_withdrawal_usage"])

    @property
    def remaining_deposit_limit(self):
        return max(Decimal("0.00"), self.daily_deposit_limit - self.daily_deposit_usage)

    @property
    def remaining_withdrawal_limit(self):
        return max(Decimal("0.00"), self.daily_withdrawal_limit - self.daily_withdrawal_usage)

    @property
    def is_shamcash_auditor(self):
        return self.role == self.Role.SHAMCASH_AUDITOR or self.is_superuser or self.is_staff or self.role in (self.Role.SUPER_ADMIN, self.Role.ADMIN, self.Role.FINANCE)

    @property
    def is_platform_staff(self):
        return (
            self.is_superuser
            or self.is_staff
            or self.role in (
                self.Role.SUPER_ADMIN,
                self.Role.ADMIN,
                self.Role.MODERATOR,
                self.Role.FINANCE,
                self.Role.SUPPORT,
            )
        )

    @property
    def is_account_active(self):
        if not self.is_active:
            return False
        if self.status == self.Status.BANNED:
            return False
        if self.status == self.Status.SUSPENDED:
            if self.is_permanently_suspended:
                return False
            if self.suspension_expires_at and self.suspension_expires_at > timezone.now():
                return False
        return True


class ModerationLog(TimeStampedModel):
    user = models.ForeignKey(User, related_name="moderation_history", on_delete=models.CASCADE, verbose_name="المستخدم المستهدف")
    moderator = models.ForeignKey(User, related_name="performed_moderations", on_delete=models.SET_NULL, null=True, verbose_name="المشرف")
    action = models.CharField(max_length=100, verbose_name="الإجراء")
    previous_state = models.JSONField(default=dict, blank=True, verbose_name="الحالة السابقة")
    new_state = models.JSONField(default=dict, blank=True, verbose_name="الحالة الجديدة")
    reason = models.TextField(verbose_name="السبب")
    internal_notes = models.TextField(blank=True, verbose_name="ملاحظات داخلية")

    class Meta:
        ordering = ["-created_at"]
        verbose_name = "سجل إشراف"
        verbose_name_plural = "سجلات الإشراف"


class ActivityLog(TimeStampedModel):
    user = models.ForeignKey(User, related_name="activities", on_delete=models.CASCADE)
    action = models.CharField(max_length=100)
    description = models.TextField(blank=True)
    ip_address = models.GenericIPAddressField(null=True, blank=True)
    user_agent = models.TextField(blank=True)
    metadata = models.JSONField(default=dict, blank=True)

    class Meta:
        ordering = ["-created_at"]
        verbose_name = "سجل نشاط"
        verbose_name_plural = "سجلات النشاط"


class UserSession(TimeStampedModel):
    user = models.ForeignKey(User, related_name="device_sessions", on_delete=models.CASCADE)
    refresh_jti = models.CharField(max_length=255, db_index=True)
    ip_address = models.GenericIPAddressField(null=True, blank=True)
    user_agent = models.TextField(blank=True)
    is_active = models.BooleanField(default=True)
    last_seen_at = models.DateTimeField(null=True, blank=True)

    def __str__(self):
        return f"{self.user.email} - {self.ip_address or 'unknown'}"


class SecurityEvent(TimeStampedModel):
    class EventType(models.TextChoices):
        LOGIN = "login", "Login"
        LOGOUT = "logout", "Logout"
        PASSWORD_RESET = "password_reset", "Password reset"
        SUSPICIOUS_LOGIN = "suspicious_login", "Suspicious login"
        ADMIN_ACTION = "admin_action", "Admin action"

    user = models.ForeignKey(User, related_name="security_events", on_delete=models.CASCADE)
    event_type = models.CharField(max_length=40, choices=EventType.choices)
    ip_address = models.GenericIPAddressField(null=True, blank=True)
    country = models.CharField(max_length=100, blank=True)
    city = models.CharField(max_length=100, blank=True)
    user_agent = models.TextField(blank=True)
    metadata = models.JSONField(default=dict, blank=True)

    def __str__(self):
        return f"{self.event_type} - {self.user.email}"


class EmailVerificationToken(TimeStampedModel):
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="verification_tokens")
    token = models.CharField(max_length=100, unique=True)
    is_used = models.BooleanField(default=False)
    expires_at = models.DateTimeField()

    def is_expired(self):
        return timezone.now() > self.expires_at

    def __str__(self):
        return f"{self.user.email} - {self.token}"


class KYCRequest(TimeStampedModel):
    class Status(models.TextChoices):
        PENDING = "pending", "قيد المراجعة"
        APPROVED = "approved", "تم التوثيق"
        REJECTED = "rejected", "مرفوض"

    class DocumentType(models.TextChoices):
        NATIONAL_ID = "id", "الهوية الوطنية"
        PASSPORT = "passport", "جواز السفر"
        DRIVER_LICENSE = "license", "رخصة القيادة"

    class Gender(models.TextChoices):
        MALE = "male", "ذكر"
        FEMALE = "female", "أنثى"

    user = models.OneToOneField(User, on_delete=models.CASCADE, related_name="kyc_request")
    status = models.CharField(max_length=20, choices=Status.choices, default=Status.PENDING)
    
    # Personal Info
    nationality = models.CharField(max_length=2, choices=COUNTRIES, blank=True, default="", verbose_name="الجنسية")
    id_number = models.CharField(max_length=50, unique=True, null=True, blank=True, verbose_name="رقم الهوية / الوثيقة")
    issuing_country = models.CharField(max_length=2, choices=COUNTRIES, blank=True, default="", verbose_name="بلد إصدار الوثيقة")
    first_name = models.CharField(max_length=100, blank=True, default="", verbose_name="الاسم الأول")
    father_name = models.CharField(max_length=100, blank=True, default="", verbose_name="اسم الأب")
    last_name = models.CharField(max_length=100, blank=True, default="", verbose_name="النسبة / الكنية")
    mother_name = models.CharField(max_length=255, default="", blank=True, verbose_name="اسم الأم بالكامل")
    gender = models.CharField(max_length=10, choices=Gender.choices, default=Gender.MALE, blank=True, verbose_name="الجنس")
    date_of_birth = models.DateField(null=True, blank=True, verbose_name="تاريخ الميلاد")
    place_of_birth = models.CharField(max_length=255, blank=True, default="", verbose_name="مكان الميلاد")
    current_residence = models.TextField(blank=True, default="", verbose_name="عنوان الإقامة الحالي")
    
    document_type = models.CharField(max_length=20, choices=DocumentType.choices, default=DocumentType.NATIONAL_ID, blank=True, verbose_name="نوع الوثيقة")
    
    # Images
    identity_front = models.ImageField(upload_to="kyc/front/", null=True, blank=True, verbose_name="وجه الوثيقة")
    identity_back = models.ImageField(upload_to="kyc/back/", null=True, blank=True, verbose_name="ظهر الوثيقة")
    selfie_verification = models.ImageField(upload_to="kyc/selfie/", null=True, blank=True, verbose_name="صورة سيلفي مع الوثيقة")
    
    # Admin review
    reviewed_by = models.ForeignKey(User, on_delete=models.SET_NULL, null=True, blank=True, related_name="reviewed_kycs")
    reviewed_at = models.DateTimeField(null=True, blank=True)
    rejection_reason = models.TextField(blank=True, verbose_name="سبب الرفض")

    def save(self, *args, **kwargs):
        if not self.id_number or not str(self.id_number).strip():
            self.id_number = None
        else:
            self.id_number = str(self.id_number).strip()
        super().save(*args, **kwargs)

    class Meta:
        verbose_name = "طلب توثيق هوية"
        verbose_name_plural = "طلبات توثيق الهوية"

    def __str__(self):
        return f"KYC: {self.user.email} ({self.get_status_display()})"


class KYCSettings(TimeStampedModel):
    """Global KYC and Limit Settings."""
    # Unverified defaults
    unverified_daily_deposit_limit = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("100.00"), verbose_name="حد إيداع غير الموثقين")
    unverified_daily_withdrawal_limit = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("100.00"), verbose_name="حد سحب غير الموثقين")
    
    # Verified defaults
    verified_daily_deposit_limit = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("10000.00"), verbose_name="حد إيداع الموثقين")
    verified_daily_withdrawal_limit = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("10000.00"), verbose_name="حد سحب الموثقين")
    
    # Restricted Countries
    restricted_countries = models.JSONField(default=list, blank=True, verbose_name="الدول المحظورة (قائمة رموز ISO)")
    block_by_nationality = models.BooleanField(default=True, verbose_name="حظر حسب الجنسية")
    block_by_issuing_country = models.BooleanField(default=True, verbose_name="حظر حسب بلد إصدار الوثيقة")

    # OTP Global Settings
    otp_max_attempts = models.IntegerField(default=5, verbose_name="الحد الأقصى لمحاولات الرمز الخاطئ")
    otp_base_cooldown = models.IntegerField(default=60, verbose_name="المدة الأساسية لانتظار الرمز (بالثواني)")

    # P2P Transfer Settings
    p2p_transfer_enabled = models.BooleanField(default=True, verbose_name="تفعيل التحويل بين المستخدمين")
    require_kyc_for_transfer = models.BooleanField(default=False, verbose_name="اشتراط التوثيق للتحويل")
    require_kyc_for_store_creation = models.BooleanField(default=False, verbose_name="اشتراط التوثيق لإنشاء متجر")
    unverified_transfer_limit = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("50.00"), verbose_name="حد التحويل لغير الموثقين")
    verified_transfer_limit = models.DecimalField(max_digits=14, decimal_places=2, default=Decimal("1000.00"), verbose_name="حد التحويل للموثقين")
    transfer_fee_percent = models.DecimalField(max_digits=5, decimal_places=2, default=Decimal("0.00"), verbose_name="نسبة رسوم التحويل (%)")
    auto_deduct_debt_on_deposit = models.BooleanField(
        default=True,
        verbose_name="خصم الدين تلقائياً عند الإيداع",
        help_text="عند التفعيل: أي عملية إيداع تسدد رصيد الدين أولاً وينقص مبلغ الدين. عند التعطيل: يبقى رصيد الدين كما هو ويُضاف المبلغ المودع كرصيد نقدي فوقه."
    )
    
    # Quick Deposit Amounts Configuration
    quick_deposit_amounts = models.JSONField(
        default=dict,
        blank=True,
        verbose_name="فئات الإيداع السريع",
        help_text='{"USD": [1, 5, 10, ...], "SYP": [100, 500, ...]}'
    )

    governorate_shipping_fees = models.JSONField(
        default=dict,
        blank=True,
        verbose_name="رسوم التوصيل حسب المحافظة",
        help_text='{"aleppo": {"fee_usd": 0, "is_free": true, "eta": "..."}}'
    )

    DEFAULT_QUICK_AMOUNTS = {
        "USD": [1, 5, 10, 20, 25, 30, 50, 100, 200, 500, 1000],
        "SYP": [100, 500, 1000, 2000, 5000, 10000],
    }

    def get_quick_amounts(self, currency_code=None):
        data = self.quick_deposit_amounts if isinstance(self.quick_deposit_amounts, dict) else {}
        if currency_code:
            code = str(currency_code).upper().strip()
            val = data.get(code)
            if val is not None and isinstance(val, list):
                return val
            return self.DEFAULT_QUICK_AMOUNTS.get(code, [5, 10, 20, 50, 100, 200])
        res = dict(self.DEFAULT_QUICK_AMOUNTS)
        try:
            from apps.common.models import Currency
            for curr in Currency.all_objects.filter(is_active=True):
                c_code = curr.code.upper()
                if c_code not in res:
                    res[c_code] = [5, 10, 20, 50, 100, 200]
        except Exception:
            pass
        for k, v in data.items():
            if isinstance(v, list):
                res[k] = v
        return res

    def get_shipping_rates(self, syp_rate=15000.0):
        from apps.orders.syria_shipping import build_shipping_rates_list
        return build_shipping_rates_list(self.governorate_shipping_fees, syp_rate=syp_rate)

    class Meta:
        verbose_name = "إعدادات التوثيق والحدود"
        verbose_name_plural = "إعدادات التوثيق والحدود"

    def __str__(self):
        return "إعدادات التوثيق العالمية"

    @classmethod
    def get_settings(cls):
        obj, created = cls.objects.get_or_create(id=1)
        return obj


class OTPToken(TimeStampedModel):
    class Purpose(models.TextChoices):
        REGISTRATION = "registration", "Registration"
        LOGIN = "login", "Login"
        PASSWORD_RESET = "password_reset", "Password Reset"
        DEPOSIT = "deposit", "Deposit"
        PURCHASE = "purchase", "Purchase"
        WITHDRAW = "withdraw", "Withdraw"
        EMAIL_CHANGE = "email_change", "Email Change"

    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="otp_tokens")
    code = models.CharField(max_length=6)
    purpose = models.CharField(max_length=20, choices=Purpose.choices)
    is_used = models.BooleanField(default=False)
    expires_at = models.DateTimeField()

    def is_expired(self):
        return timezone.now() > self.expires_at

    def __str__(self):
        return f"{self.user.email} - {self.code} ({self.purpose})"
