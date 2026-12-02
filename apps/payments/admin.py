from django.contrib import admin
from apps.payments.models import (
    DepositRequest,
    PaymentGatewayIntegration,
    PaymentMethod,
    SyriatelCashApiLog,
    SyriatelCashConfig,
    SyriatelCashTransaction,
    WithdrawalRequest,
)


@admin.register(PaymentMethod)
class PaymentMethodAdmin(admin.ModelAdmin):
    list_display = ("name", "method_type", "is_active", "is_maintenance_mode", "can_deposit", "can_withdraw", "display_order")
    list_filter = ("method_type", "is_active", "is_maintenance_mode", "can_deposit", "can_withdraw")
    search_fields = ("name", "provider_name")
    ordering = ("display_order", "name")


from django.utils.html import format_html


@admin.register(PaymentGatewayIntegration)
class PaymentGatewayIntegrationAdmin(admin.ModelAdmin):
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
