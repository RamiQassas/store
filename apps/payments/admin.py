from django import forms
from django.conf import settings
from django.contrib import admin
from django.utils.html import format_html
from apps.payments.models import (
    DepositRequest,
    PaymentGatewayIntegration,
    PaymentMethod,
    SyriatelCashApiLog,
    SyriatelCashConfig,
    SyriatelCashTransaction,
    WithdrawalRequest,
)


class _MaskedGatewayAdminForm(forms.ModelForm):
    """Protects API keys and secrets in Django Admin (write-only; never exposes plaintext)."""

    class Meta:
        model = PaymentGatewayIntegration
        fields = "__all__"
        widgets = {
            "api_key": forms.PasswordInput(render_value=False, attrs={"autocomplete": "new-password"}),
            "api_secret": forms.PasswordInput(render_value=False, attrs={"autocomplete": "new-password"}),
            "webhook_secret": forms.PasswordInput(render_value=False, attrs={"autocomplete": "new-password"}),
        }

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        if getattr(settings, "NAITS_MASK_API_SECRETS", True):
            for fname in ("api_key", "api_secret", "webhook_secret"):
                if fname in self.fields:
                    self.fields[fname].required = False
                    if self.instance and self.instance.pk and getattr(self.instance, fname, ""):
                        self.fields[fname].widget.attrs["placeholder"] = "•••••••• (محفوظ ومخفي لأغراض الأمان)"

    def _preserve_secret(self, fname):
        val = (self.cleaned_data.get(fname) or "").strip()
        if not val and self.instance and self.instance.pk:
            return getattr(self.instance, fname, "")
        return val

    def clean_api_key(self):
        return self._preserve_secret("api_key")

    def clean_api_secret(self):
        return self._preserve_secret("api_secret")

    def clean_webhook_secret(self):
        return self._preserve_secret("webhook_secret")


class _MaskedSyriatelConfigAdminForm(forms.ModelForm):
    """Protects Syriatel Cash API credentials and tokens in Django Admin."""

    class Meta:
        model = SyriatelCashConfig
        fields = "__all__"
        widgets = {
            "password": forms.PasswordInput(render_value=False, attrs={"autocomplete": "new-password"}),
            "cached_token": forms.PasswordInput(render_value=False, attrs={"autocomplete": "new-password"}),
        }

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        if getattr(settings, "NAITS_MASK_API_SECRETS", True):
            for fname in ("password", "cached_token"):
                if fname in self.fields:
                    self.fields[fname].required = False
                    if self.instance and self.instance.pk and getattr(self.instance, fname, ""):
                        self.fields[fname].widget.attrs["placeholder"] = "•••••••• (محفوظ ومخفي لأغراض الأمان)"

    def clean_password(self):
        val = (self.cleaned_data.get("password") or "").strip()
        if not val and self.instance and self.instance.pk:
            return self.instance.password
        return val

    def clean_cached_token(self):
        val = (self.cleaned_data.get("cached_token") or "").strip()
        if not val and self.instance and self.instance.pk:
            return self.instance.cached_token
        return val


@admin.register(PaymentMethod)
class PaymentMethodAdmin(admin.ModelAdmin):
    list_display = ("name", "method_type", "is_active", "is_maintenance_mode", "can_deposit", "can_withdraw", "display_order")
    list_filter = ("method_type", "is_active", "is_maintenance_mode", "can_deposit", "can_withdraw")
    search_fields = ("name", "provider_name")
    ordering = ("display_order", "name")


@admin.register(PaymentGatewayIntegration)
class PaymentGatewayIntegrationAdmin(admin.ModelAdmin):
    form = _MaskedGatewayAdminForm
    list_display = ("name", "logo_preview", "provider", "mode", "terminal_id", "store", "is_active", "can_deposit", "can_withdraw", "last_health_status")
    list_filter = ("provider", "mode", "is_active", "can_deposit", "can_withdraw")
    search_fields = ("name", "terminal_id", "base_url")

    def logo_preview(self, obj):
        url = obj.logo_url
        if url:
            return format_html('<img src="{}" style="height: 24px; width: 24px; object-fit: contain; border-radius: 4px;" />', url)
        return "-"
    logo_preview.short_description = "الشعار"


@admin.register(DepositRequest)
class DepositRequestAdmin(admin.ModelAdmin):
    list_display = ("user", "payment_method", "amount", "final_amount", "currency", "status", "created_at")
    list_filter = ("status", "payment_method", "currency")
    search_fields = ("user__email", "transaction_id", "customer_note")
    readonly_fields = ("fee_amount", "final_amount", "reviewed_at", "reviewed_by")
    date_hierarchy = "created_at"


@admin.register(WithdrawalRequest)
class WithdrawalRequestAdmin(admin.ModelAdmin):
    list_display = ("user", "payment_method", "amount", "final_amount", "currency", "status", "created_at")
    list_filter = ("status", "payment_method", "currency")
    search_fields = ("user__email", "admin_note")
    readonly_fields = ("fee_amount", "final_amount", "reviewed_at", "reviewed_by")
    date_hierarchy = "created_at"



@admin.register(SyriatelCashConfig)
class SyriatelCashConfigAdmin(admin.ModelAdmin):
    form = _MaskedSyriatelConfigAdminForm
    list_display = ("merchant_msisdn", "username", "base_url", "store", "is_active", "token_expires_at", "updated_at")
    list_filter = ("is_active",)
    search_fields = ("merchant_msisdn", "username", "base_url")


@admin.register(SyriatelCashTransaction)
class SyriatelCashTransactionAdmin(admin.ModelAdmin):
    list_display = (
        "transaction_id",
        "amount",
        "customer_msisdn",
        "merchant_msisdn",
        "status",
        "last_error_code",
        "delivery_uncertain",
        "needs_syriatel_refund_review",
        "created_at",
    )
    list_filter = ("status", "delivery_uncertain", "needs_syriatel_refund_review")
    search_fields = ("transaction_id", "customer_msisdn", "merchant_msisdn")
    date_hierarchy = "created_at"


@admin.register(SyriatelCashApiLog)
class SyriatelCashApiLogAdmin(admin.ModelAdmin):
    list_display = (
        "method_name",
        "transaction_id",
        "merchant_msisdn",
        "response_status_code",
        "response_error_code",
        "is_success",
        "http_delivered",
        "is_retry",
        "duration_ms",
        "created_at",
    )
    list_filter = ("method_name", "is_success", "http_delivered", "is_retry")
    search_fields = ("transaction_id", "merchant_msisdn", "response_error_desc")
    date_hierarchy = "created_at"
