from functools import wraps
from django.core.exceptions import PermissionDenied
from django.shortcuts import redirect
from apps.accounts.models import User

PLATFORM_ONLY_CONTROL_PREFIXES = (
    "/control/backup",
    "/control/compliance",
    "/control/kyc",
    "/control/gateways",
    "/control/payment-gateways",
    "/control/security",
    "/control/audit",
    "/control/staff",
    "/control/shamcash",
    "/control/saas",
    "/control/stores",
    "/control/plans",
    "/control/system",
    "/control/maintenance",
)

CUSTOM_PERMISSION_PREFIX_MAP = {
    "orders": ("/control/orders",),
    "products": ("/control/products", "/control/categories", "/control/coupons", "/control/suggestions", "/control/variants", "/control/camera-studio"),
    "finance": ("/control/wallets", "/control/deposits", "/control/withdrawals", "/control/transfers", "/control/debts", "/control/recharge-cards", "/control/quick-amounts", "/control/currencies", "/control/payment-methods", "/control/payment-gateways", "/control/shamcash", "/control/mtn", "/control/syriatel"),
    "users": ("/control/users",),
    "support": ("/control/support", "/control/chat", "/control/notifications", "/control/testimonials", "/control/announcements", "/control/quick-replies"),
    "settings": ("/control/features", "/control/social-media", "/control/apicontrol", "/control/api-integrations", "/control/backup", "/control/system", "/control/maintenance", "/control/db-maintenance"),
    "reports": ("/control/reports", "/control/audit-logs", "/control/geo-stats", "/control/stats"),
}


def _has_custom_permission_for_path(user, path):
    perms = getattr(user, "custom_permissions", None) or []
    if not isinstance(perms, list) or not perms:
        return None
    norm_path = (path or "").lower()
    if norm_path in ("/control", "/control/"):
        return True
    for perm_key in perms:
        prefixes = CUSTOM_PERMISSION_PREFIX_MAP.get(perm_key, ())
        if any(norm_path.startswith(p) for p in prefixes):
            return True
    return False


def role_required(allowed_roles):
    """
    Decorator for views that checks whether the user has one of the allowed roles.
    Superadmins always have access.
    """
    def decorator(view_func):
        @wraps(view_func)
        def _wrapped_view(request, *args, **kwargs):
            if not request.user.is_authenticated:
                return redirect('site_login')

            is_super = (
                request.user.is_superuser
                or getattr(request.user, "role", None) == User.Role.SUPER_ADMIN
            )

            # Superadmin-only views require platform superadmin regardless of store context
            if list(allowed_roles) == [User.Role.SUPER_ADMIN]:
                if is_super:
                    return view_func(request, *args, **kwargs)
                raise PermissionDenied

            # Subdomain store context
            active_store = getattr(request, 'store', None)
            if active_store:
                is_platform_staff = (
                    is_super
                    or request.user.is_staff
                    or getattr(request.user, "role", None) in [
                        User.Role.SUPER_ADMIN,
                        User.Role.ADMIN,
                        User.Role.FINANCE,
                        User.Role.SUPPORT,
                        User.Role.MODERATOR,
                    ]
                )
                if not is_platform_staff:
                    if any(request.path.startswith(prefix) for prefix in PLATFORM_ONLY_CONTROL_PREFIXES):
                        raise PermissionDenied

                is_store_admin_or_staff = (
                    active_store.owner_id == request.user.pk or
                    request.user.store_employments.filter(store=active_store).exists() or
                    is_platform_staff
                )
                if is_store_admin_or_staff or request.user.role in allowed_roles:
                    return view_func(request, *args, **kwargs)
                raise PermissionDenied

            if is_super:
                return view_func(request, *args, **kwargs)

            custom_perm_check = _has_custom_permission_for_path(request.user, request.path)
            if custom_perm_check is not None:
                if custom_perm_check:
                    return view_func(request, *args, **kwargs)
                raise PermissionDenied

            if request.user.role in allowed_roles:
                return view_func(request, *args, **kwargs)

            # Allow verified merchants and store owners managing merchant routes
            if request.path.startswith('/merchant/'):
                if (
                    getattr(request.user, "role", None) in [User.Role.VERIFIED_MERCHANT, User.Role.ADMIN, User.Role.SUPER_ADMIN]
                    or (hasattr(request.user, "owned_stores") and request.user.owned_stores.exists())
                ):
                    return view_func(request, *args, **kwargs)
            
            raise PermissionDenied
        return _wrapped_view
    return decorator

# Specific Role Decorators
def staff_required(view_func):
    return role_required([User.Role.SUPER_ADMIN, User.Role.ADMIN, User.Role.SUPPORT, User.Role.FINANCE, User.Role.MODERATOR])(view_func)

def super_admin_required(view_func):
    @wraps(view_func)
    def _wrapped_view(request, *args, **kwargs):
        if not request.user.is_authenticated:
            return redirect('site_login')
        if request.user.is_superuser or getattr(request.user, "role", None) == User.Role.SUPER_ADMIN:
            return view_func(request, *args, **kwargs)
        raise PermissionDenied
    return _wrapped_view

def admin_required(view_func):
    return role_required([User.Role.SUPER_ADMIN, User.Role.ADMIN])(view_func)

def finance_required(view_func):
    return role_required([User.Role.SUPER_ADMIN, User.Role.ADMIN, User.Role.FINANCE])(view_func)

def support_required(view_func):
    return role_required([User.Role.SUPER_ADMIN, User.Role.ADMIN, User.Role.SUPPORT])(view_func)

def kyc_required(view_func):
    return role_required([User.Role.SUPER_ADMIN, User.Role.ADMIN, User.Role.MODERATOR])(view_func)
