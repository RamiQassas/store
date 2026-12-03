from django.conf import settings

def webpush_settings(request):
    """
    Exposes VAPID public key to all templates for browser push subscription.
    """
    return {
        "VAPID_PUBLIC_KEY": getattr(settings, "VAPID_PUBLIC_KEY", "")
    }

def common_context(request):
    from apps.common.models import Currency, SiteAnnouncement, SiteFeatureFlag
    from apps.accounts.models import KYCRequest
    from apps.notifications.models import Notification
    
    active_store = getattr(request, "store", None)
    user = getattr(request, "user", None)
    is_staff = user.is_staff if (user and user.is_authenticated) else False
    
    if active_store:
        all_currencies = Currency.all_objects.filter(store=active_store, is_active=True).order_by("display_order", "code")
    else:
        all_currencies = Currency.all_objects.filter(store__isnull=True, is_active=True).order_by("display_order", "code")

    # Load feature flags for current store/platform
    features = SiteFeatureFlag.get_all_flags_dict(store=active_store)

    # Load active site payment gateways dynamically from DB with real names and logos
    site_gateways = []
    try:
        from apps.payments.models import PaymentGatewayIntegration, PaymentMethod
        from apps.common.tenant_utils import bypass_tenant_filter
        from django.db.models import Q
        with bypass_tenant_filter():
            if active_store:
                gw_qs = list(PaymentGatewayIntegration.all_objects.filter(
                    store=active_store,
                    is_active=True
                ))
            else:
                gw_qs = list(PaymentGatewayIntegration.all_objects.filter(
                    store__isnull=True,
                    is_active=True
                ))

            def _gw_order(g):
                if g.provider == "sham_cash": return 0
                if g.provider == "paymera": return 1
                return 2

            gw_qs.sort(key=_gw_order)
            seen_providers = set()
            for g in gw_qs:
                if g.provider in seen_providers:
                    continue
                seen_providers.add(g.provider)

                pm = PaymentMethod.all_objects.filter(gateway=g, is_active=True).first()
                if g.provider == "sham_cash":
                    default_name = "شام كاش (ShamCash)"
                elif g.provider == "paymera":
                    default_name = "بيميرا (Paymera)"
                else:
                    default_name = g.get_provider_display() or g.name
                name = (g.name if g.name and not any(ch in g.name for ch in ['\ufffd', '?']) else "") or (pm.name if pm and pm.name and not any(ch in pm.name for ch in ['\ufffd', '?']) else "") or default_name

                logo_url = ""
                # Priority 1: Gateway logo uploaded by store owner
                if g.logo:
                    try:
                        if g.logo.name and "shamcash.svg" not in g.logo.name:
                            logo_url = g.logo.url
                    except Exception:
                        pass
                # Priority 2: PaymentMethod logo uploaded by store owner
                if not logo_url and pm and pm.logo:
                    try:
                        if pm.logo.name and "shamcash.svg" not in pm.logo.name:
                            logo_url = pm.logo.url
                    except Exception:
                        pass
                # Priority 3: Gateway logo_url property
                if not logo_url and getattr(g, "logo_url", None):
                    logo_url = g.logo_url
                # Priority 4: PaymentMethod logo_url property
                if not logo_url and pm and getattr(pm, "logo_url", None):
                    logo_url = pm.logo_url

                site_gateways.append({
                    "provider": g.provider,
                    "name": name,
                    "logo_url": logo_url,
                })
    except Exception:
        pass

    naits_hide = getattr(settings, "NAITS_HIDE_SENSITIVE_PAGES", False)
    if naits_hide and isinstance(features, dict):
        features = dict(features)
        features["feature_p2p_transfers"] = False
        features["feature_recharge_cards"] = False
        features["feature_sub_stores"] = False
        features["feature_stores_directory"] = False
        features["feature_kyc"] = False
    context = {
        "ALL_CURRENCIES": all_currencies,
        "available_currencies": all_currencies,
        "SITE_GATEWAYS": site_gateways,
        "PENDING_KYC_COUNT": 0 if naits_hide else (KYCRequest.objects.filter(status=KYCRequest.Status.PENDING).count() if is_staff else 0),
        "active_announcement": SiteAnnouncement.all_objects.filter(store=active_store, is_active=True).first(),
        "FEATURES": features,
        "features": features,
        "NAITS_HIDE_SENSITIVE_PAGES": naits_hide,
        "NAITS_MASK_API_SECRETS": getattr(settings, "NAITS_MASK_API_SECRETS", True),
    }
    
    if user and user.is_authenticated:
        context["UNREAD_NOTIFICATIONS_COUNT"] = Notification.objects.filter(user=user, is_read=False).count()
        context["RECENT_NOTIFICATIONS"] = Notification.objects.filter(user=user).order_by("-created_at")[:10]
        if getattr(user, "is_superuser", False) or getattr(user, "role", "") == "super_admin":
            try:
                from apps.common.auto_deploy import check_update_status
                context["SYSTEM_UPDATE"] = check_update_status(bypass_cache=False)
            except Exception:
                context["SYSTEM_UPDATE"] = {}

    return context
