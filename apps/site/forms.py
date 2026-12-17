from django import forms
from django.contrib.auth import get_user_model

User = get_user_model()


from django.contrib.auth.forms import PasswordResetForm
from django.contrib.auth.tokens import default_token_generator
from django.utils.http import urlsafe_base64_encode
from django.utils.encoding import force_bytes
from django.urls import reverse
from apps.accounts.services import send_brevo_email
from apps.orders.models import Order, Coupon
from apps.notifications.models import NotificationSetting

class CustomPasswordResetForm(PasswordResetForm):
    def save(self, domain_override=None, subject_template_name=None,
             email_template_name=None, use_https=False, token_generator=default_token_generator,
             from_email=None, request=None, html_email_template_name=None,
             extra_email_context=None):
        """
        Custom save method to use Brevo API for sending password reset emails.
        """
        email = self.cleaned_data["email"]
        active_users = User.objects.filter(email__iexact=email, is_active=True)
        
        for user in active_users:
            if not user.has_usable_password():
                continue
            
            uid = urlsafe_base64_encode(force_bytes(user.pk))
            token = token_generator.make_token(user)
            protocol = 'https' if use_https else 'http'
            domain = domain_override or (request.get_host() if request else 'raqamiyat.onrender.com')
            
            reset_url = f"{protocol}://{domain}{reverse('password_reset_confirm', kwargs={'uidb64': uid, 'token': token})}"
            
            subject = "إعادة تعيين كلمة المرور | Raqamiyat"
            
            html_content = f"""
            <div dir="rtl" style="font-family: 'Cairo', sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e2e8f0; border-radius: 12px; background-color: #ffffff; color: #1e293b;">
                <div style="text-align: center; margin-bottom: 30px;">
                    <h1 style="color: #06b6d4; margin: 0; font-size: 28px;">رقميات | Raqamiyat</h1>
                </div>
                <p style="font-size: 16px;">مرحباً <strong>{user.first_name or user.email}</strong>،</p>
                <p style="font-size: 16px; line-height: 1.6;">لقد طلبت إعادة تعيين كلمة المرور لحسابك في رقميات.</p>
                <p style="font-size: 16px; line-height: 1.6;">يرجى الضغط على الزر أدناه لتعيين كلمة مرور جديدة:</p>
                
                <div style="text-align: center; margin: 40px 0;">
                    <a href="{reset_url}" style="background-color: #06b6d4; color: #ffffff; padding: 14px 40px; text-decoration: none; border-radius: 8px; font-weight: bold; font-size: 18px; display: inline-block;">إعادة تعيين كلمة المرور</a>
                </div>
                
                <p style="font-size: 14px; color: #64748b;">إذا لم تطلب هذا التغيير، يمكنك تجاهل هذا البريد بأمان.</p>
                <p style="font-size: 12px; word-break: break-all; color: #06b6d4;">{reset_url}</p>
                
                <hr style="border: 0; border-top: 1px solid #e2e8f0; margin: 30px 0;">
                <p style="font-size: 12px; color: #94a3b8; text-align: center;">© 2026 مؤسسة رامي قصاص بن ماهر. جميع الحقوق محفوظة.</p>
            </div>
            """
            
            send_brevo_email(
                to_email=user.email,
                to_name=f"{user.first_name} {user.last_name}",
                subject=subject,
                html_content=html_content
            )


class LoginForm(forms.Form):
    email = forms.EmailField(label="البريد الإلكتروني", widget=forms.EmailInput(attrs={"placeholder": "name@example.com"}))
    password = forms.CharField(label="كلمة المرور", widget=forms.PasswordInput(attrs={"placeholder": "********"}))


INTERNATIONAL_PHONE_RULES = {
    "SY": {"name": "سوريا", "dial": "+963", "min_len": 9, "max_len": 9, "starts": ("9",), "example": "962685312 أو 0962685312"},
    "AE": {"name": "الإمارات", "dial": "+971", "min_len": 9, "max_len": 9, "starts": ("5",), "example": "501234567"},
    "SA": {"name": "السعودية", "dial": "+966", "min_len": 9, "max_len": 9, "starts": ("5",), "example": "501234567"},
    "LB": {"name": "لبنان", "dial": "+961", "min_len": 7, "max_len": 8, "starts": ("3", "7", "8", "9"), "example": "71123456"},
    "JO": {"name": "الأردن", "dial": "+962", "min_len": 9, "max_len": 9, "starts": ("7",), "example": "791234567"},
    "IQ": {"name": "العراق", "dial": "+964", "min_len": 10, "max_len": 10, "starts": ("7",), "example": "7701234567"},
    "EG": {"name": "مصر", "dial": "+20", "min_len": 10, "max_len": 10, "starts": ("1",), "example": "1012345678"},
    "TR": {"name": "تركيا", "dial": "+90", "min_len": 10, "max_len": 10, "starts": ("5",), "example": "5301234567"},
    "KW": {"name": "الكويت", "dial": "+965", "min_len": 8, "max_len": 8, "starts": ("5", "6", "9"), "example": "50123456"},
    "QA": {"name": "قطر", "dial": "+974", "min_len": 8, "max_len": 8, "starts": ("3", "5", "6", "7"), "example": "55123456"},
    "OM": {"name": "عُمان", "dial": "+968", "min_len": 8, "max_len": 8, "starts": ("7", "9"), "example": "92123456"},
    "BH": {"name": "البحرين", "dial": "+973", "min_len": 8, "max_len": 8, "starts": ("3", "6"), "example": "33123456"},
    "DE": {"name": "ألمانيا", "dial": "+49", "min_len": 10, "max_len": 11, "starts": ("1",), "example": "15123456789"},
    "SE": {"name": "السويد", "dial": "+46", "min_len": 9, "max_len": 9, "starts": ("7",), "example": "701234567"},
    "US": {"name": "الولايات المتحدة", "dial": "+1", "min_len": 10, "max_len": 10, "starts": (), "example": "2025550123"},
    "GB": {"name": "بريطانيا", "dial": "+44", "min_len": 10, "max_len": 10, "starts": ("7",), "example": "7400123456"},
}


def normalize_and_validate_international_phone(raw_phone, country_code="SY", required=False):
    import re
    raw = str(raw_phone or "").strip()
    if not raw:
        if required:
            raise ValueError("يرجى إدخال رقم الهاتف بالتنسيق الدولي.")
        return None

    arabic_digits = str.maketrans("٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹", "01234567890123456789")
    cleaned = raw.translate(arabic_digits)
    for ch in (" ", "-", "(", ")", "\u200e", "\u200f", "\u00a0"):
        cleaned = cleaned.replace(ch, "")

    if not re.match(r"^\+?\d+$", cleaned):
        raise ValueError("رقم الهاتف غير صالح، يرجى استخدام الأرقام فقط بدون حروف أو رموز.")

    code = str(country_code or "SY").strip().upper()
    if code not in INTERNATIONAL_PHONE_RULES:
        code = "SY"

    # Auto-detect known international prefix if pasted with + or 00
    if cleaned.startswith("+") or cleaned.startswith("00"):
        stripped_intl = cleaned[1:] if cleaned.startswith("+") else cleaned[2:]
        matched_code = None
        for c_key, c_rule in sorted(INTERNATIONAL_PHONE_RULES.items(), key=lambda x: len(x[1]["dial"]), reverse=True):
            dial_digits = c_rule["dial"].lstrip("+")
            if stripped_intl.startswith(dial_digits):
                matched_code = c_key
                cleaned = stripped_intl[len(dial_digits):]
                break
        if matched_code:
            code = matched_code
        else:
            cleaned = stripped_intl

    rule = INTERNATIONAL_PHONE_RULES[code]
    dial_digits = rule["dial"].lstrip("+")
    if cleaned.startswith(dial_digits) and len(cleaned) > rule["max_len"]:
        cleaned = cleaned[len(dial_digits):]

    # Strip trunk zero (e.g. Syria 0962685312 -> 962685312)
    while cleaned.startswith("0") and len(cleaned) > 1:
        cleaned = cleaned[1:]

    if not cleaned:
        raise ValueError("يرجى إدخال أرقام الهاتف بعد رمز النداء.")

    if len(cleaned) < rule["min_len"]:
        raise ValueError(
            f"رقم الهاتف قصير جداً لنداء {rule['name']} ({rule['dial']}): المطلوب {rule['min_len']} أرقام على الأقل (مثال: {rule['example']})."
        )
    if len(cleaned) > rule["max_len"]:
        raise ValueError(
            f"رقم الهاتف طويل جداً وتجاوز الحد المسموح به لنداء {rule['name']} ({rule['max_len']} أرقام بعد {rule['dial']})."
        )
    if rule["starts"] and not cleaned.startswith(rule["starts"]):
        starts_disp = " أو ".join(rule["starts"])
        raise ValueError(
            f"رقم الهاتف غير صالح لنداء {rule['name']}: يجب أن يبدأ بـ {starts_disp} (مثال: {rule['example']})."
        )
    if len(set(cleaned)) <= 1:
        raise ValueError("رقم الهاتف غير صالح، يرجى إدخال رقم حقيقي صحيح.")

    return f"{rule['dial']}{cleaned}"


class RegisterForm(forms.Form):
    first_name = forms.CharField(
        label="الاسم الأول",
        max_length=150,
        required=True,
        widget=forms.TextInput(attrs={"placeholder": "الاسم الأول"}),
        error_messages={"required": "يرجى إدخال الاسم الأول."},
    )
    last_name = forms.CharField(
        label="الاسم الأخير",
        max_length=150,
        required=True,
        widget=forms.TextInput(attrs={"placeholder": "الاسم الأخير (الكنية)"}),
        error_messages={"required": "يرجى إدخال الاسم الأخير (الكنية)."},
    )
    email = forms.EmailField(
        label="البريد الإلكتروني",
        widget=forms.EmailInput(attrs={"placeholder": "name@example.com"}),
        error_messages={
            "required": "يرجى إدخال البريد الإلكتروني.",
            "invalid": "يرجى إدخال بريد إلكتروني صحيح.",
        },
    )
    phone_country = forms.CharField(required=False, initial="SY", max_length=8)
    phone = forms.CharField(
        label="الهاتف",
        max_length=32,
        required=True,
        widget=forms.TextInput(attrs={"placeholder": "962685312 أو 0962685312"}),
        error_messages={"required": "يرجى إدخال رقم الهاتف بالتنسيق الدولي."},
    )
    password = forms.CharField(
        label="كلمة المرور",
        widget=forms.PasswordInput(attrs={"placeholder": "8 خانات على الأقل"}),
        min_length=8,
        error_messages={
            "required": "يرجى إدخال كلمة المرور.",
            "min_length": "كلمة المرور قصيرة جداً، يجب ألا تقل عن 8 خانات (أحرف أو أرقام أو رموز).",
        },
    )
    confirm_password = forms.CharField(
        label="تأكيد كلمة المرور",
        widget=forms.PasswordInput(attrs={"placeholder": "تأكيد كلمة المرور"}),
        error_messages={
            "required": "يرجى تأكيد كلمة المرور.",
        },
    )

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        self.fields["first_name"].required = True
        self.fields["last_name"].required = True
        self.fields["phone"].required = True

    def clean_first_name(self):
        val = (self.cleaned_data.get("first_name") or "").strip()
        if len(val) < 2:
            raise forms.ValidationError("يرجى إدخال الاسم الأول (حرفان على الأقل).")
        return val

    def clean_last_name(self):
        val = (self.cleaned_data.get("last_name") or "").strip()
        if len(val) < 2:
            raise forms.ValidationError("يرجى إدخال الاسم الأخير / الكنية (حرفان على الأقل).")
        return val

    def clean_email(self):
        from apps.common.tenant_utils import get_current_store, bypass_tenant_filter
        email = self.cleaned_data["email"].lower()
        active_store = get_current_store()
        with bypass_tenant_filter():
            if active_store:
                if User.all_objects.filter(email__iexact=email, store=active_store).exists():
                    raise forms.ValidationError("هذا البريد الإلكتروني مسجل مسبقاً في هذا المتجر.")
            else:
                if User.all_objects.filter(email__iexact=email, store__isnull=True).exists():
                    raise forms.ValidationError("هذا البريد الإلكتروني مسجل مسبقاً في منصة رقميات.")
        return email

    def clean_phone(self):
        raw_phone = (self.cleaned_data.get("phone") or "").strip()
        country = (self.data.get("phone_country") or self.cleaned_data.get("phone_country") or "SY").strip().upper()
        try:
            phone = normalize_and_validate_international_phone(raw_phone, country_code=country, required=True)
        except ValueError as exc:
            raise forms.ValidationError(str(exc))

        # Check for duplicates in tenant context
        from apps.common.tenant_utils import get_current_store, bypass_tenant_filter
        active_store = get_current_store()
        with bypass_tenant_filter():
            if active_store:
                if User.all_objects.filter(phone=phone, store=active_store).exists():
                    raise forms.ValidationError("رقم الهاتف هذا مسجل مسبقاً في هذا المتجر.")
            else:
                if User.all_objects.filter(phone=phone, store__isnull=True).exists():
                    raise forms.ValidationError("رقم الهاتف هذا مسجل مسبقاً.")

        return phone

    def clean(self):
        cleaned_data = super().clean()
        raw_password = self.data.get("password", "")
        raw_confirm = self.data.get("confirm_password", "")

        if raw_password and not raw_password.strip():
            self.add_error("password", "لا يمكن أن تكون كلمة المرور مسافات فارغة فقط.")

        if raw_password and raw_confirm and raw_password != raw_confirm:
            if "confirm_password" not in self.errors:
                self.add_error("confirm_password", "كلمتا المرور غير متطابقتين.")
        elif raw_password and not raw_confirm and "confirm_password" not in self.errors:
            self.add_error("confirm_password", "يرجى تأكيد كلمة المرور.")
        
        return cleaned_data


from apps.common.models import Currency
from apps.payments.models import PaymentGatewayIntegration, PaymentMethod

class CurrencyForm(forms.ModelForm):
    class Meta:
        model = Currency
        fields = ["name", "code", "symbol", "buy_rate", "sell_rate", "conversion_method", "decimal_places", "display_order", "is_active", "is_default"]
        widgets = {
            "name": forms.TextInput(attrs={"class": "builder-input"}),
            "code": forms.TextInput(attrs={"class": "builder-input"}),
            "symbol": forms.TextInput(attrs={"class": "builder-input"}),
            "buy_rate": forms.NumberInput(attrs={"class": "builder-input", "step": "0.000001"}),
            "sell_rate": forms.NumberInput(attrs={"class": "builder-input", "step": "0.000001"}),
            "conversion_method": forms.Select(attrs={"class": "builder-input"}),
            "decimal_places": forms.NumberInput(attrs={"class": "builder-input"}),
            "display_order": forms.NumberInput(attrs={"class": "builder-input"}),
        }


class PaymentMethodForm(forms.ModelForm):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        self.fields['capital_exchange_rate'].required = False
        self.fields['capital_exchange_rate'].initial = '1.000000'

    class Meta:
        model = PaymentMethod
        fields = [
            "name", "method_type", "logo", "description",
            "display_order", "is_active", "is_maintenance_mode", "requires_kyc",
            "can_deposit", "can_withdraw", "supported_currencies",
            "deposit_min_amount", "deposit_max_amount", "deposit_instructions", "deposit_qr_image",
            "withdrawal_min_amount", "withdrawal_max_amount", "withdrawal_instructions",
            "is_unlimited", "daily_deposit_limit", "daily_withdrawal_limit",
            "monthly_deposit_limit", "monthly_withdrawal_limit",
            "global_deposit_cap", "global_deposit_usage",
            "global_withdrawal_cap", "global_withdrawal_usage",
            "deposit_info_schema", "withdrawal_info_schema",
            "deposit_form_schema", "withdrawal_form_schema",
            "deposit_fee_settings", "withdrawal_fee_settings",
            "capital_exchange_rate", "deposit_exchange_rate", "withdrawal_exchange_rate",
            "gateway"
        ]
        widgets = {
            "name": forms.TextInput(attrs={"class": "builder-input"}),
            "method_type": forms.TextInput(attrs={"class": "builder-input"}),
            "gateway": forms.Select(attrs={"class": "builder-input"}),
            "display_order": forms.NumberInput(attrs={"class": "builder-input"}),
            "deposit_min_amount": forms.NumberInput(attrs={"class": "builder-input"}),
            "deposit_max_amount": forms.NumberInput(attrs={"class": "builder-input"}),
            "withdrawal_min_amount": forms.NumberInput(attrs={"class": "builder-input"}),
            "withdrawal_max_amount": forms.NumberInput(attrs={"class": "builder-input"}),
            "is_unlimited": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
            "daily_deposit_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "daily_withdrawal_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "monthly_deposit_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "monthly_withdrawal_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "global_deposit_cap": forms.NumberInput(attrs={"class": "builder-input"}),
            "global_deposit_usage": forms.NumberInput(attrs={"class": "builder-input"}),
            "global_withdrawal_cap": forms.NumberInput(attrs={"class": "builder-input"}),
            "global_withdrawal_usage": forms.NumberInput(attrs={"class": "builder-input"}),
            "capital_exchange_rate": forms.NumberInput(attrs={"class": "builder-input", "step": "0.000001"}),
            "deposit_exchange_rate": forms.NumberInput(attrs={"class": "builder-input", "step": "0.000001"}),
            "withdrawal_exchange_rate": forms.NumberInput(attrs={"class": "builder-input", "step": "0.000001"}),
            "description": forms.Textarea(attrs={"rows": 3, "class": "builder-input"}),
            "deposit_instructions": forms.Textarea(attrs={"rows": 3, "class": "builder-input"}),
            "withdrawal_instructions": forms.Textarea(attrs={"rows": 3, "class": "builder-input"}),
            "deposit_info_schema": forms.Textarea(attrs={"rows": 5, "class": "font-mono text-xs builder-input"}),
            "withdrawal_info_schema": forms.Textarea(attrs={"rows": 5, "class": "font-mono text-xs builder-input"}),
            "deposit_form_schema": forms.Textarea(attrs={"rows": 5, "class": "font-mono text-xs builder-input"}),
            "withdrawal_form_schema": forms.Textarea(attrs={"rows": 5, "class": "font-mono text-xs builder-input"}),
            "deposit_fee_settings": forms.Textarea(attrs={"rows": 3, "class": "font-mono text-xs builder-input"}),
            "withdrawal_fee_settings": forms.Textarea(attrs={"rows": 3, "class": "font-mono text-xs builder-input"}),
            "supported_currencies": forms.CheckboxSelectMultiple(),
        }


class PaymentGatewayIntegrationForm(forms.ModelForm):
    base_url = forms.CharField(
        required=False,
        label="رابط API الأساسي",
        widget=forms.TextInput(attrs={"class": "builder-input", "placeholder": "", "dir": "ltr"}),
    )

    class Meta:
        model = PaymentGatewayIntegration
        fields = [
            "name", "logo", "provider", "mode", "terminal_id", "base_url", "api_key", "api_secret",
            "webhook_secret", "is_active", "is_coming_soon", "is_maintenance_mode", "can_deposit", "can_withdraw",
            "supported_assets", "settings",
        ]
        widgets = {
            "name": forms.TextInput(attrs={"class": "builder-input", "placeholder": "اسم البوابة"}),
            "logo": forms.FileInput(attrs={"class": "builder-input", "accept": "image/*"}),
            "provider": forms.Select(attrs={"class": "builder-input"}),
            "mode": forms.Select(attrs={"class": "builder-input"}),
            "terminal_id": forms.TextInput(attrs={"class": "builder-input", "placeholder": ""}),
            "base_url": forms.TextInput(attrs={"class": "builder-input", "placeholder": "", "dir": "ltr"}),
            "api_key": forms.PasswordInput(render_value=False, attrs={"class": "builder-input", "autocomplete": "new-password", "dir": "ltr"}),
            "api_secret": forms.PasswordInput(render_value=False, attrs={"class": "builder-input", "autocomplete": "new-password", "dir": "ltr"}),
            "webhook_secret": forms.PasswordInput(render_value=False, attrs={"class": "builder-input", "autocomplete": "new-password", "dir": "ltr"}),
            "is_active": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
            "is_coming_soon": forms.CheckboxInput(attrs={"class": "rounded text-amber-400"}),
            "is_maintenance_mode": forms.CheckboxInput(attrs={"class": "rounded text-rose-400"}),
            "can_deposit": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
            "can_withdraw": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
            "supported_assets": forms.Textarea(attrs={"rows": 4, "class": "font-mono text-xs builder-input", "placeholder": "[\"USDT-TRC20\", \"USDT-BEP20\"]"}),
            "settings": forms.Textarea(attrs={"rows": 5, "class": "font-mono text-xs builder-input", "placeholder": "{}"}),
        }

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        for opt_field in ("terminal_id", "base_url", "api_key", "api_secret", "webhook_secret", "supported_assets", "settings"):
            if opt_field in self.fields:
                self.fields[opt_field].required = False
        if self.instance and self.instance.pk:
            for sec_field in ("api_key", "api_secret", "webhook_secret"):
                if getattr(self.instance, sec_field, "") and sec_field in self.fields:
                    self.fields[sec_field].widget.attrs["placeholder"] = "•••••••• محفوظ ومؤمّن — اتركه فارغاً للإبقاء عليه"

    def clean_base_url(self):
        val = (self.cleaned_data.get("base_url") or "").strip().rstrip("/")
        provider = self.data.get("provider") or (self.instance.provider if self.instance and self.instance.pk else "")
        mode = self.data.get("mode") or (self.instance.mode if self.instance and self.instance.pk else "live")
        if provider == PaymentGatewayIntegration.Provider.SHAM_CASH:
            from apps.payments.shamcash import ShamCashClient
            return ShamCashClient.normalize_base_url(val, mode=mode)
        if val and not val.startswith(("http://", "https://")):
            val = f"https://{val}"
        return val

    def clean_api_key(self):
        val = (self.cleaned_data.get("api_key") or "").strip()
        if not val and self.instance and self.instance.pk and self.instance.api_key:
            return self.instance.api_key
        return val

    def clean_api_secret(self):
        val = (self.cleaned_data.get("api_secret") or "").strip()
        if not val and self.instance and self.instance.pk and self.instance.api_secret:
            return self.instance.api_secret
        return val

    def clean_webhook_secret(self):
        val = (self.cleaned_data.get("webhook_secret") or "").strip()
        if not val and self.instance and self.instance.pk and self.instance.webhook_secret:
            return self.instance.webhook_secret
        return val

    def clean_supported_assets(self):
        val = self.cleaned_data.get("supported_assets")
        return val if isinstance(val, list) else []

    def clean_settings(self):
        val = self.cleaned_data.get("settings")
        data = dict(val) if isinstance(val, dict) else {}
        if self.cleaned_data.get("provider") == PaymentGatewayIntegration.Provider.SHAM_CASH:
            data.pop("agent_key", None)
            data.pop("secret_key", None)
        return data


class ModerateUserForm(forms.ModelForm):
    class Meta:
        model = User
        fields = [
            "role", "status", "tier", "phone", "is_kyc_verified", "otp_exempt",
            "daily_deposit_limit", "daily_withdrawal_limit",
            "restriction_withdrawals", "restriction_deposits", "restriction_purchases",
            "suspension_reason", "admin_notes", "suspension_expires_at", "is_permanently_suspended"
        ]
        widgets = {
            "role": forms.Select(attrs={"class": "modern-input"}),
            "status": forms.Select(attrs={"class": "modern-input"}),
            "tier": forms.Select(attrs={"class": "modern-input"}),
            "phone": forms.TextInput(attrs={"class": "modern-input", "placeholder": "+963..."}),
            "daily_deposit_limit": forms.NumberInput(attrs={"class": "modern-input", "step": "0.01"}),
            "daily_withdrawal_limit": forms.NumberInput(attrs={"class": "modern-input", "step": "0.01"}),
            "suspension_expires_at": forms.DateTimeInput(attrs={"type": "datetime-local", "class": "modern-input"}),
            "suspension_reason": forms.Textarea(attrs={"rows": 3, "class": "modern-input", "placeholder": "سبب الإيقاف..."}),
            "admin_notes": forms.Textarea(attrs={"rows": 3, "class": "modern-input", "placeholder": "ملاحظات داخلية..."}),
            "restriction_withdrawals": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
            "restriction_deposits": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
            "restriction_purchases": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
            "is_permanently_suspended": forms.CheckboxInput(attrs={"class": "rounded text-rose-500"}),
            "is_kyc_verified": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
        }

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        for f in [
            "phone", "is_kyc_verified", "daily_deposit_limit", "daily_withdrawal_limit",
            "restriction_withdrawals", "restriction_deposits", "restriction_purchases",
            "suspension_reason", "admin_notes", "suspension_expires_at", "is_permanently_suspended"
        ]:
            if f in self.fields:
                self.fields[f].required = False

    def clean_daily_deposit_limit(self):
        val = self.cleaned_data.get("daily_deposit_limit")
        if val is None and self.instance and self.instance.pk:
            return self.instance.daily_deposit_limit
        return val or Decimal("100.00")

    def clean_daily_withdrawal_limit(self):
        val = self.cleaned_data.get("daily_withdrawal_limit")
        if val is None and self.instance and self.instance.pk:
            return self.instance.daily_withdrawal_limit
        return val or Decimal("100.00")

    def clean_phone(self):
        phone = (self.cleaned_data.get("phone") or "").strip()
        if not phone:
            return None
        qs = User.objects.filter(phone=phone)
        if self.instance.pk:
            qs = qs.exclude(pk=self.instance.pk)
        if qs.exists():
            raise forms.ValidationError("رقم الهاتف هذا مسجل مسبقاً لمستخدم آخر.")
        return phone


from apps.accounts.models import KYCRequest, KYCSettings
from apps.common.countries import COUNTRIES

from apps.common.models import SocialMediaLink

class SocialMediaLinkForm(forms.ModelForm):
    class Meta:
        model = SocialMediaLink
        fields = ["name", "url", "icon_image", "icon_class", "is_active", "display_order"]
        widgets = {
            "name": forms.TextInput(attrs={"class": "builder-input"}),
            "url": forms.URLInput(attrs={"class": "builder-input", "placeholder": "https://..."}),
            "icon_class": forms.TextInput(attrs={"class": "builder-input", "placeholder": "fab fa-facebook"}),
            "display_order": forms.NumberInput(attrs={"class": "builder-input"}),
        }

class KYCSettingsForm(forms.ModelForm):
    restricted_countries_list = forms.MultipleChoiceField(
        label="الدول المحظورة",
        choices=COUNTRIES,
        required=False,
        widget=forms.SelectMultiple(attrs={"class": "builder-input select2", "style": "height: 200px;"}),
        help_text="اختر دولة أو أكثر لمنع التوثيق منها."
    )

    class Meta:
        model = KYCSettings
        fields = [
            "unverified_daily_deposit_limit", "unverified_daily_withdrawal_limit", "unverified_transfer_limit",
            "verified_daily_deposit_limit", "verified_daily_withdrawal_limit", "verified_transfer_limit",
            "p2p_transfer_enabled", "require_kyc_for_transfer", "require_kyc_for_store_creation", "transfer_fee_percent",
            "block_by_nationality", "block_by_issuing_country",
            "otp_max_attempts", "otp_base_cooldown"
        ]
        widgets = {
            "unverified_daily_deposit_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "unverified_daily_withdrawal_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "unverified_transfer_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "verified_daily_deposit_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "verified_daily_withdrawal_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "verified_transfer_limit": forms.NumberInput(attrs={"class": "builder-input"}),
            "transfer_fee_percent": forms.NumberInput(attrs={"class": "builder-input", "step": "0.01"}),
            "p2p_transfer_enabled": forms.CheckboxInput(attrs={"class": "form-check-input"}),
            "require_kyc_for_transfer": forms.CheckboxInput(attrs={"class": "form-check-input"}),
            "require_kyc_for_store_creation": forms.CheckboxInput(attrs={"class": "form-check-input"}),
            "block_by_nationality": forms.CheckboxInput(attrs={"class": "form-check-input"}),
            "block_by_issuing_country": forms.CheckboxInput(attrs={"class": "form-check-input"}),
            "otp_max_attempts": forms.NumberInput(attrs={"class": "builder-input"}),
            "otp_base_cooldown": forms.NumberInput(attrs={"class": "builder-input"}),
        }

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        if self.instance and self.instance.restricted_countries:
            self.fields["restricted_countries_list"].initial = self.instance.restricted_countries

    def save(self, commit=True):
        instance = super().save(commit=False)
        instance.restricted_countries = self.cleaned_data.get("restricted_countries_list", [])
        if commit:
            instance.save()
        return instance


class ChangePasswordForm(forms.Form):
    current_password = forms.CharField(label="كلمة المرور الحالية", required=False, widget=forms.PasswordInput(attrs={"class": "builder-input", "placeholder": "********"}))
    new_password = forms.CharField(
        label="كلمة المرور الجديدة",
        widget=forms.PasswordInput(attrs={"class": "builder-input", "placeholder": "********"}),
        min_length=10,
        error_messages={
            "required": "يرجى إدخال كلمة المرور الجديدة.",
            "min_length": "كلمة المرور الجديدة قصيرة جداً، يجب ألا تقل عن 10 خانات."
        }
    )
    confirm_password = forms.CharField(
        label="تأكيد كلمة المرور الجديدة",
        widget=forms.PasswordInput(attrs={"class": "builder-input", "placeholder": "********"}),
        error_messages={
            "required": "يرجى تأكيد كلمة المرور الجديدة."
        }
    )

    def __init__(self, *args, **kwargs):
        self.has_password = kwargs.pop('has_password', True)
        super().__init__(*args, **kwargs)
        if not self.has_password:
            self.fields['current_password'].required = False
            self.fields['current_password'].widget = forms.HiddenInput()

    def clean_new_password(self):
        password = self.cleaned_data.get("new_password")
        if password:
            if not any(char.isdigit() for char in password):
                raise forms.ValidationError("يجب أن تحتوي كلمة المرور على رقم واحد على الأقل.")
            if not any(char.isupper() for char in password):
                raise forms.ValidationError("يجب أن تحتوي كلمة المرور على حرف كبير واحد على الأقل.")
        return password

    def clean(self):
        cleaned_data = super().clean()
        raw_new = self.data.get("new_password", "")
        raw_confirm = self.data.get("confirm_password", "")

        if raw_new and raw_confirm and raw_new != raw_confirm:
            self.add_error("confirm_password", "كلمات المرور غير متطابقة.")
            self.add_error("new_password", "كلمة المرور الجديدة وتأكيدها غير متطابقتين.")
        elif raw_new and not raw_confirm:
            self.add_error("confirm_password", "يرجى تأكيد كلمة المرور الجديدة.")
        return cleaned_data


class KYCRequestForm(forms.ModelForm):
    class Meta:
        model = KYCRequest
        fields = [
            "nationality", "issuing_country", "document_type", "id_number",
            "first_name", "father_name", "last_name",
            "mother_name", "gender", "date_of_birth", "place_of_birth", "current_residence",
            "identity_front", "identity_back", "selfie_verification"
        ]
        widgets = {
            "nationality": forms.Select(attrs={"class": "builder-input searchable-select"}),
            "issuing_country": forms.Select(attrs={"class": "builder-input searchable-select"}),
            "date_of_birth": forms.DateInput(attrs={"type": "date", "class": "builder-input"}),
            "current_residence": forms.Textarea(attrs={"rows": 3, "class": "builder-input"}),
            "id_number": forms.TextInput(attrs={"class": "builder-input"}),
            "first_name": forms.TextInput(attrs={"class": "builder-input"}),
            "father_name": forms.TextInput(attrs={"class": "builder-input"}),
            "last_name": forms.TextInput(attrs={"class": "builder-input"}),
            "mother_name": forms.TextInput(attrs={"class": "builder-input", "placeholder": "الاسم الثلاثي للأم"}),
            "place_of_birth": forms.TextInput(attrs={"class": "builder-input"}),
            "document_type": forms.Select(attrs={"class": "builder-input"}),
            "gender": forms.Select(attrs={"class": "builder-input"}),
        }

    def clean_id_number(self):
        id_number = self.cleaned_data.get("id_number", "")
        if not id_number or not str(id_number).strip():
            return None
        id_number = str(id_number).strip()
        # Check for duplicate ID number across all accounts (excluding current instance)
        qs = KYCRequest.objects.filter(id_number__iexact=id_number)
        if self.instance.pk:
            qs = qs.exclude(pk=self.instance.pk)

        if qs.exists():
            raise forms.ValidationError("هذا الرقم الوطني موجود سابقاً، إذا كنت تعتقد أن هذا خطأ تواصل مع الإدارة.")
        return id_number

    def __init__(self, *args, **kwargs):
        is_admin = kwargs.pop('is_admin', False)
        user = kwargs.pop('user', None)
        super().__init__(*args, **kwargs)
        
        if is_admin:
            # When admin edits or creates KYC, NOTHING is required - accept partial or empty info
            for field_name, field in self.fields.items():
                field.required = False
        else:
            # Add phone field if missing on user (None or empty string)
            if user and (user.phone is None or user.phone == ''):
                self.fields['phone'] = forms.CharField(
                    label="رقم الهاتف",
                    max_length=32,
                    widget=forms.TextInput(attrs={"class": "builder-input", "placeholder": "05xxxxxxxx"}),
                    required=True,
                    help_text="رقم الهاتف مطلوب لإتمام عملية التوثيق."
                )

            # Add password fields if user doesn't have a password (social signup)
            if user and not user.has_usable_password():
                self.fields['password'] = forms.CharField(
                    label="تعيين كلمة مرور (إجباري للتوثيق)",
                    min_length=10,
                    widget=forms.PasswordInput(attrs={"class": "builder-input", "placeholder": "********"}),
                    required=True,
                    help_text="مطلوب: يجب تعيين كلمة مرور لحسابك لضمان أمانه والقدرة على الدخول مستقبلاً."
                )
                self.fields['confirm_password'] = forms.CharField(
                    label="تأكيد كلمة المرور",
                    widget=forms.PasswordInput(attrs={"class": "builder-input", "placeholder": "********"}),
                    required=True
                )

            # Ensure all fields are required for users, but allow optional images for admin updates
            # OR if the user already has images uploaded (persistent images)
            for field_name, field in self.fields.items():
                if field_name in ["identity_front", "identity_back", "selfie_verification"]:
                    if self.instance and self.instance.pk and getattr(self.instance, field_name):
                        field.required = False
                    else:
                        field.required = True
                elif field_name in ['phone', 'password', 'confirm_password']:
                    field.required = True
                else:
                    field.required = True

    def clean(self):
        cleaned_data = super().clean()
        password = cleaned_data.get("password")
        confirm_password = cleaned_data.get("confirm_password")

        if password and confirm_password and password != confirm_password:
            self.add_error("confirm_password", "كلمات المرور غير متطابقة.")
        
        if password:
            if not any(char.isdigit() for char in password):
                self.add_error("password", "يجب أن تحتوي كلمة المرور على رقم واحد على الأقل.")
            if not any(char.isupper() for char in password):
                self.add_error("password", "يجب أن تحتوي كلمة المرور على حرف كبير واحد على الأقل.")
        
        return cleaned_data

class UserPrivacyForm(forms.ModelForm):
    class Meta:
        model = User
        fields = ["show_full_name"]
        widgets = {
            "show_full_name": forms.CheckboxInput(attrs={"class": "sr-only peer"}),
        }

class NotificationSettingForm(forms.ModelForm):
    class Meta:
        model = NotificationSetting
        exclude = ["user"]
        widgets = {
            "is_enabled": forms.CheckboxInput(attrs={"class": "sr-only peer"}),
            # User preferences
            "in_app_orders": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "in_app_financial": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "in_app_support": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "in_app_kyc": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "in_app_promotions": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "push_orders": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "push_financial": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "push_support": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "push_kyc": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "push_promotions": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "email_orders": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "email_financial": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "email_support": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "email_kyc": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "email_promotions": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            # Admin preferences
            "admin_new_deposit": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "admin_new_withdrawal": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "admin_new_order": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "admin_new_support": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "admin_new_kyc": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
            "admin_email_notifications": forms.CheckboxInput(attrs={"class": "w-4 h-4"}),
        }

    def __init__(self, *args, **kwargs):
        is_staff = kwargs.pop("is_staff", False)
        super().__init__(*args, **kwargs)
        if not is_staff:
            # Hide admin fields for regular users
            admin_fields = [f for f in self.fields if f.startswith("admin_")]
            for field in admin_fields:
                self.fields.pop(field)

from apps.common.models import Currency, SocialMediaLink, SiteAnnouncement, PlatformStatistic, Testimonial

class TestimonialForm(forms.ModelForm):
    class Meta:
        model = Testimonial
        fields = ['text', 'rating', 'display_name_publicly']
        widgets = {
            'text': forms.Textarea(attrs={'class': 'auth-input h-32 resize-none', 'placeholder': 'شاركنا تجربتك مع رقميات...'}),
            'rating': forms.Select(choices=[(i, f"{i} ★") for i in range(5, 0, -1)], attrs={'class': 'auth-input'}),
            'display_name_publicly': forms.CheckboxInput(attrs={'class': 'w-4 h-4'}),
        }

class PlatformStatisticForm(forms.ModelForm):
    class Meta:
        model = PlatformStatistic
        fields = '__all__'
        widgets = {
            'label': forms.TextInput(attrs={'class': 'builder-input'}),
            'value_override': forms.NumberInput(attrs={'class': 'builder-input'}),
            'icon_class': forms.TextInput(attrs={'class': 'builder-input'}),
            'display_order': forms.NumberInput(attrs={'class': 'builder-input'}),
        }

from apps.catalog.models import Category, Product, ProductVariant, ProductSuggestion

class ProductSuggestionForm(forms.ModelForm):
    class Meta:
        model = ProductSuggestion
        fields = ["product_name", "category_name", "description"]
        widgets = {
            "product_name": forms.TextInput(attrs={"class": "builder-input", "placeholder": "مثال: هاتف سامسونج Galaxy S24 أو لابتوب Dell XPS"}),
            "category_name": forms.TextInput(attrs={"class": "builder-input", "placeholder": "مثال: هواتف ذكية أو حواسيب وملحقاتها"}),
            "description": forms.Textarea(attrs={"class": "builder-input", "rows": 4, "placeholder": "صف مواصفات الجهاز المطلوب أو ضع رابطاً له إن وجد..."}),
        }

class CategoryForm(forms.ModelForm):
    class Meta:
        model = Category
        fields = ["name", "parent", "image", "is_active", "sort_order"]
        widgets = {
            "name": forms.TextInput(attrs={"class": "builder-input"}),
            "parent": forms.Select(attrs={"class": "builder-input"}),
            "image": forms.FileInput(attrs={"class": "builder-input"}),
            "sort_order": forms.NumberInput(attrs={"class": "builder-input"}),
        }

class CouponForm(forms.ModelForm):
    limit_to_tiers_list = forms.MultipleChoiceField(
        label="محدد لفئات معينة",
        choices=User.Tier.choices,
        required=False,
        widget=forms.SelectMultiple(attrs={"class": "builder-input", "style": "height: 100px;"})
    )

    class Meta:
        model = Coupon
        fields = [
            "code", "match_mode", "discount_type", "discount_percent", "discount_amount", "min_order_amount", "max_uses", "max_uses_per_user",
            "is_active", "is_verified_only", "expires_at", "valid_for_users_before", "valid_for_users_after",
            "limit_to_products", "apply_to_all_products",
            "limit_to_users", "limit_to_area", "allow_area_type", "limit_to_place_of_birth",
            "limit_to_ip_countries", "limit_to_ip_cities"
        ]
        widgets = {
            "code": forms.TextInput(attrs={"class": "builder-input", "placeholder": "WELCOME2026"}),
            "match_mode": forms.Select(attrs={"class": "builder-input"}),
            "discount_type": forms.Select(attrs={"class": "builder-input", "onchange": "toggleDiscountFields()"}),
            "discount_percent": forms.NumberInput(attrs={"class": "builder-input", "step": "0.01"}),
            "discount_amount": forms.NumberInput(attrs={"class": "builder-input", "step": "0.01"}),
            "min_order_amount": forms.NumberInput(attrs={"class": "builder-input", "step": "0.01"}),
            "max_uses": forms.NumberInput(attrs={"class": "builder-input"}),
            "max_uses_per_user": forms.NumberInput(attrs={"class": "builder-input"}),
            "expires_at": forms.DateTimeInput(attrs={"type": "datetime-local", "class": "builder-input"}),
            "valid_for_users_before": forms.DateTimeInput(attrs={"type": "datetime-local", "class": "builder-input"}),
            "valid_for_users_after": forms.DateTimeInput(attrs={"type": "datetime-local", "class": "builder-input"}),
            "limit_to_products": forms.SelectMultiple(attrs={"class": "builder-input searchable-select"}),
            "limit_to_users": forms.SelectMultiple(attrs={"class": "builder-input searchable-select", "style": "height: 150px;"}),
            "limit_to_area": forms.TextInput(attrs={"class": "builder-input", "placeholder": "كلمة دلالية للبحث في العنوان"}),
            "allow_area_type": forms.Select(attrs={"class": "builder-input"}),
            "limit_to_place_of_birth": forms.TextInput(attrs={"class": "builder-input", "placeholder": "كلمة دلالية للبحث في محل الولادة"}),
            "limit_to_ip_countries": forms.SelectMultiple(choices=COUNTRIES, attrs={"class": "builder-input select2", "style": "height: 100px;"}),
            "limit_to_ip_cities": forms.SelectMultiple(attrs={"class": "builder-input select2-tags"}),
        }

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        if self.instance and self.instance.limit_to_tiers:
            self.fields["limit_to_tiers_list"].initial = self.instance.limit_to_tiers
        
        # Make limit_to_ip_cities support arbitrary dynamic choices 
        # since it's a tagging select.
        self.fields['limit_to_ip_cities'].choices = [
            (c, c) for c in (self.instance.limit_to_ip_cities if self.instance and self.instance.limit_to_ip_cities else [])
        ]
        self.fields['limit_to_ip_cities'].required = False

    def clean_limit_to_ip_countries(self):
        val = self.cleaned_data.get("limit_to_ip_countries")
        return val if val is not None else []

    def clean_limit_to_ip_cities(self):
        # We need to grab it directly from POST because dynamic choices might fail validation
        if self.data:
            val = self.data.getlist("limit_to_ip_cities")
            return [v.strip() for v in val if v.strip()]
        
        val = self.cleaned_data.get("limit_to_ip_cities", [])
        if isinstance(val, str):
            return [v.strip() for v in val.split(",") if v.strip()]
        return val if val is not None else []

    def save(self, commit=True):
        instance = super().save(commit=False)
        instance.limit_to_tiers = self.cleaned_data.get("limit_to_tiers_list", [])
        
        # Ensure list fields are never None
        if instance.limit_to_ip_countries is None:
            instance.limit_to_ip_countries = []
        if instance.limit_to_ip_cities is None:
            instance.limit_to_ip_cities = []
            
        if commit:
            instance.save()
            self.save_m2m() # Required for ManyToManyField limit_to_users
        return instance


class ProductForm(forms.ModelForm):
    sort_order = forms.IntegerField(required=False, initial=0, label="ترتيب العرض", widget=forms.NumberInput(attrs={"class": "builder-input"}))
    
    class Meta:
        model = Product
        fields = [
            "product_type", "name", "category", "image", "cover_image", "thumbnail",
            "description", "instructions", "is_active", "is_featured", "is_out_of_stock", "is_sale", "is_api_product", "api_provider", "sort_order", "delivery_time_display", "form_schema",
            "track_inventory", "quantity", "low_stock_threshold"
        ]
        widgets = {
            "product_type": forms.Select(attrs={"class": "builder-input"}),
            "name": forms.TextInput(attrs={"class": "builder-input"}),
            "category": forms.Select(attrs={"class": "builder-input"}),
            "description": forms.Textarea(attrs={"rows": 4, "class": "builder-input"}),
            "instructions": forms.Textarea(attrs={"rows": 4, "class": "builder-input"}),
            "delivery_time_display": forms.TextInput(attrs={"class": "builder-input", "placeholder": "مثال: 5-15 دقيقة"}),
            "form_schema": forms.Textarea(attrs={"rows": 5, "placeholder": '{"version": 1, "fields": []}', "class": "builder-input font-mono text-xs"}),
            "image": forms.FileInput(attrs={"class": "builder-input"}),
            "cover_image": forms.FileInput(attrs={"class": "builder-input"}),
            "thumbnail": forms.FileInput(attrs={"class": "builder-input"}),
            "quantity": forms.NumberInput(attrs={"class": "builder-input"}),
            "low_stock_threshold": forms.NumberInput(attrs={"class": "builder-input"}),
            "api_provider": forms.Select(attrs={"class": "builder-input"}),
        }


class VariantForm(forms.ModelForm):
    class Meta:
        model = ProductVariant
        fields = ["name", "sku", "price", "cost", "discount_percent", "is_sale", "estimated_delivery_minutes", "is_active", "is_temporarily_disabled", "sort_order", "api_product_id"]
        widgets = {
            "name": forms.TextInput(attrs={"class": "builder-input"}),
            "sku": forms.TextInput(attrs={"class": "builder-input"}),
            "price": forms.NumberInput(attrs={"class": "builder-input", "step": "0.01"}),
            "cost": forms.NumberInput(attrs={"class": "builder-input", "step": "0.01"}),
            "discount_percent": forms.NumberInput(attrs={"class": "builder-input", "step": "0.01"}),
            "estimated_delivery_minutes": forms.NumberInput(attrs={"class": "builder-input"}),
            "sort_order": forms.NumberInput(attrs={"class": "builder-input"}),
            "api_product_id": forms.NumberInput(attrs={"class": "builder-input", "placeholder": "رقم المنتج في API المزود (مثل: 365)"}),
        }

from apps.support.models import SupportSettings, ChatCannedReply

class SupportSettingsForm(forms.ModelForm):
    class Meta:
        model = SupportSettings
        fields = ["welcome_message"]
        widgets = {
            "welcome_message": forms.Textarea(attrs={"class": "builder-input", "rows": 3}),
        }

class ChatCannedReplyForm(forms.ModelForm):
    class Meta:
        model = ChatCannedReply
        fields = ["title", "body", "is_active"]
        widgets = {
            "title": forms.TextInput(attrs={"class": "builder-input"}),
            "body": forms.Textarea(attrs={"class": "builder-input", "rows": 4}),
        }

from apps.common.models import SiteAnnouncement

class SendNotificationForm(forms.Form):
    TARGET_CHOICES = [
        ("all", "الجميع"),
        ("tier", "فئة محددة"),
        ("individual", "مستخدم محدد (بريد، اسم، هاتف)"),
    ]
    TIER_CHOICES = User.Tier.choices

    target = forms.ChoiceField(label="المستهدف", choices=TARGET_CHOICES, initial="all", widget=forms.RadioSelect(attrs={"class": "flex gap-4"}))
    tier = forms.ChoiceField(label="الفئة", choices=TIER_CHOICES, required=False, widget=forms.Select(attrs={"class": "builder-input"}))
    user_identifier = forms.CharField(label="معرف المستخدم", required=False, widget=forms.TextInput(attrs={"class": "builder-input", "placeholder": "البريد أو الاسم أو الهاتف", "autocomplete": "off"}))
    
    CHANNEL_CHOICES = [
        ("all", "الكل (إشعار داخلي + دفع + بريد)"),
        ("in_app", "إشعار داخلي فقط"),
        ("push", "إشعار دفع (Push) فقط"),
        ("email", "بريد إلكتروني فقط"),
    ]
    channels = forms.ChoiceField(label="وسيلة الإرسال", choices=CHANNEL_CHOICES, initial="all", widget=forms.Select(attrs={"class": "builder-input"}))
    
    title = forms.CharField(label="العنوان", max_length=150, widget=forms.TextInput(attrs={"class": "builder-input", "placeholder": "عنوان الإشعار"}))
    body = forms.CharField(label="المحتوى", widget=forms.Textarea(attrs={"class": "builder-input", "rows": 4, "placeholder": "نص الإشعار"}))
    action_url = forms.CharField(label="رابط (اختياري)", required=False, widget=forms.TextInput(attrs={"class": "builder-input", "placeholder": "/dashboard/"}))

class SiteAnnouncementForm(forms.ModelForm):
    class Meta:
        model = SiteAnnouncement
        fields = ["store", "text", "link", "is_active", "background_color", "text_color"]
        widgets = {
            "store": forms.Select(attrs={"class": "builder-input"}),
            "text": forms.Textarea(attrs={"class": "builder-input", "rows": 3}),
            "link": forms.URLInput(attrs={"class": "builder-input"}),
            "background_color": forms.TextInput(attrs={"class": "builder-input", "type": "color"}),
            "text_color": forms.TextInput(attrs={"class": "builder-input", "type": "color"}),
        }

    def __init__(self, *args, **kwargs):
        is_merchant = kwargs.pop("is_merchant", False)
        super().__init__(*args, **kwargs)
        if is_merchant:
            if "store" in self.fields:
                del self.fields["store"]
        else:
            self.fields["store"].required = False
            self.fields["store"].label = "المتجر (اتركه فارغاً للموقع الرئيسي)"
            self.fields["store"].empty_label = "الموقع الرئيسي (عام)"

class AdminChatForm(forms.Form):
    user_identifier = forms.CharField(label="معرف المستخدم", widget=forms.TextInput(attrs={"class": "builder-input", "placeholder": "البريد أو الاسم أو الهاتف", "autocomplete": "off"}))
    subject = forms.CharField(label="الموضوع", max_length=180, widget=forms.TextInput(attrs={"class": "builder-input", "placeholder": "موضوع التذكرة"}))
    message = forms.CharField(label="الرسالة الأولى", widget=forms.Textarea(attrs={"class": "builder-input", "rows": 5, "placeholder": "اكتب رسالتك للعميل هنا..."}))


from apps.catalog.models import APIIntegration

class APIIntegrationForm(forms.ModelForm):
    class Meta:
        model = APIIntegration
        fields = ["provider", "name", "base_url", "api_token", "is_active", "allow_sub_stores"]
        widgets = {
            "provider": forms.Select(attrs={"class": "builder-input"}),
            "name": forms.TextInput(attrs={"class": "builder-input", "placeholder": "مثال: رقميات"}),
            "base_url": forms.URLInput(attrs={"class": "builder-input", "placeholder": "https://api.alkasr-vip.com/client/api أو https://tafa3olcard.com/api/v1/client-api"}),
            "api_token": forms.PasswordInput(render_value=False, attrs={"class": "builder-input", "autocomplete": "new-password", "placeholder": "أدخل الرمز السري للاتصال بالـ API", "dir": "ltr"}),
            "is_active": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
            "allow_sub_stores": forms.CheckboxInput(attrs={"class": "rounded text-cyan"}),
        }

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        if self.instance and self.instance.pk and self.instance.api_token and "api_token" in self.fields:
            self.fields["api_token"].required = False
            self.fields["api_token"].widget.attrs["placeholder"] = "•••••••• محفوظ ومؤمّن — اتركه فارغاً للإبقاء عليه"

    def clean_api_token(self):
        val = (self.cleaned_data.get("api_token") or "").strip()
        if not val and self.instance and self.instance.pk and self.instance.api_token:
            return self.instance.api_token
        return val
