from django.conf import settings
from django.conf.urls.static import static
from django.contrib import admin
from django.urls import include, path, re_path
from rest_framework.decorators import api_view, permission_classes
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.routers import DefaultRouter
from rest_framework_simplejwt.views import TokenRefreshView

from apps.accounts.views import LoginView, RegisterView, UserSessionViewSet
from apps.catalog.views import CategoryViewSet, ProductViewSet
from apps.notifications.views import NotificationViewSet
from apps.orders.views import CouponViewSet, OrderViewSet
from apps.payments.views import DepositRequestViewSet, PaymentMethodViewSet, WithdrawalRequestViewSet
from apps.services.views import ServiceViewSet
from apps.wallets.views import WalletViewSet
from apps.common.views import protected_media

router = DefaultRouter()
router.register("categories", CategoryViewSet, basename="category")
router.register("products", ProductViewSet, basename="product")
router.register("wallets", WalletViewSet, basename="wallet")
router.register("payment-methods", PaymentMethodViewSet, basename="payment-method")
router.register("deposits", DepositRequestViewSet, basename="deposit")
router.register("withdrawals", WithdrawalRequestViewSet, basename="withdrawal")
router.register("orders", OrderViewSet, basename="order")
router.register("coupons", CouponViewSet, basename="coupon")
router.register("notifications", NotificationViewSet, basename="notification")
router.register("services", ServiceViewSet, basename="service")
router.register("sessions", UserSessionViewSet, basename="session")


@api_view(["GET"])
@permission_classes([AllowAny])
def health(request):
    return Response({"status": "ok", "service": "digital-marketplace"})


import hmac
import threading

from django.http import HttpResponse, HttpResponseForbidden, HttpResponseNotFound, JsonResponse
from django.views.decorators.csrf import csrf_exempt
from django.views.decorators.http import require_GET, require_POST
import subprocess

from apps.site.seo_views import sitemap_xml_view, custom_404_view, custom_500_view

def robots_txt(request):
    host = request.get_host()
    scheme = "https" if (request.is_secure() or request.headers.get("X-Forwarded-Proto") == "https") else "http"
    content = (
        "User-agent: *\n"
        "Allow: /\n"
        "Allow: /catalog/\n"
        "Allow: /stores/\n"
        "Allow: /privacy-policy/\n"
        "Allow: /terms-of-service/\n"
        "Allow: /refund-policy/\n"
        "Allow: /contact/\n"
        "Allow: /media/\n"
        "Allow: /static/\n"
        "Disallow: /control/\n"
        "Disallow: /dashboard/\n"
        "Disallow: /api/\n"
        "Disallow: /payments/\n"
        "Disallow: /auth/\n"
        "Disallow: /ajax/\n"
        f"\nSitemap: {scheme}://{host}/sitemap.xml\n"
    )
    return HttpResponse(content, content_type="text/plain")

@require_POST
@csrf_exempt
def deploy_webhook(request, secret_token):
    """Legacy deployment hook, disabled unless explicitly configured."""
    token = settings.LEGACY_DEPLOY_WEBHOOK_TOKEN
    if not settings.AUTO_DEPLOY_ENABLED or not token:
        return HttpResponseNotFound()
    if not hmac.compare_digest(str(secret_token), token):
        return HttpResponseForbidden("Invalid secret token")

    def run_deploy():
        try:
            subprocess.run(["git", "pull", "origin", "master"], cwd="/app", check=True, timeout=60)
            subprocess.run(["python", "manage.py", "remap_alkasr_catalog"], cwd="/app", check=True, timeout=120)
        except (OSError, subprocess.SubprocessError):
            # The operation is intentionally not reflected to an unauthenticated caller.
            return

    threading.Thread(target=run_deploy, daemon=True).start()
    return JsonResponse({"status": "accepted"}, status=202)


@require_GET
def version_view(request):
    """Public liveness endpoint with diagnostic catalog stats (internal breakdown restricted to superusers)."""
    from apps.catalog.models import Product, ProductVariant, Category
    from apps.providers.models import ProviderProfile, ProviderProduct
    from apps.common.auto_deploy import get_local_commit_sha

    payload = {
        "status": "online",
    }
    if request.user.is_authenticated and request.user.is_superuser:
        from django.db import models
        stores_info = list(Product.all_objects.values('store', 'store__name', 'store__subdomain').annotate(cnt=models.Count('id')))
        profiles_info = list(ProviderProfile.all_objects.values('id', 'provider_name', 'store_id', 'store__name', 'store__subdomain'))
        payload.update({
            "commit": get_local_commit_sha(),
            "products_active_count": Product.all_objects.filter(is_active=True).count(),
            "categories_active": Category.all_objects.filter(is_active=True).count(),
            "provider_products_count": ProviderProduct.objects.count(),
            "provider_products_active": ProviderProduct.objects.filter(is_active=True).count(),
            "products_all_count": Product.all_objects.count(),
            "products_store_null_active": Product.all_objects.filter(store__isnull=True, is_active=True).count(),
            "variants_count": ProductVariant.objects.count(),
            "variants_active": ProductVariant.objects.filter(is_active=True).count(),
            "categories_count": Category.all_objects.count(),
            "stores_breakdown": stores_info,
            "profiles_breakdown": profiles_info,
        })
    return JsonResponse(payload)


@require_GET
def debug_provider_products(request):
    if not settings.DEBUG:
        return JsonResponse({"detail": "Not found."}, status=404)
    if not (request.user.is_authenticated and request.user.is_superuser):
        return JsonResponse({"detail": "Authentication required."}, status=403)
    from apps.providers.models import ProviderProduct
    from apps.catalog.models import ProductVariant

    prods = []
    for p in ProviderProduct.objects.all():
        v = ProductVariant.objects.filter(api_product_id=p.remote_id).first()
        if not v:
            v = ProductVariant.objects.filter(sku__endswith=f"-{p.remote_id}").first()
        prods.append({
            "id": p.id,
            "remote_id": p.remote_id,
            "name": p.name,
            "local_name": p.local_name,
            "cost_price": str(p.cost_price),
            "product_type": p.product_type,
            "qty_min": p.qty_min,
            "qty_max": p.qty_max,
            "qty_list": p.qty_list,
            "category": p.category.name if p.category else None,
            "parent_category": p.category.parent.name if p.category and p.category.parent else None,
            "variant_price": str(v.price) if v else None,
            "variant_name": v.name if v else None,
            "variant_qty_type": (v.metadata or {}).get("qty_type") if v else None,
            "variant_meta": v.metadata if v else None,
        })
    return JsonResponse({"count": len(prods), "products": prods})


@require_GET
def alkasr_raw_products(request):
    if not settings.DEBUG:
        return JsonResponse({"detail": "Not found."}, status=404)
    if not (request.user.is_authenticated and request.user.is_superuser):
        return JsonResponse({"detail": "Authentication required."}, status=403)
    from apps.providers.models import ProviderProfile
    from services.provider.alkasr.client import AlkasrClient
    profile = ProviderProfile.all_objects.filter(is_active=True).first()
    if not profile:
        return JsonResponse({"error": "No profile"})
    client = AlkasrClient(api_token=profile.api_token, base_url=profile.base_url, profile=profile)
    raw = client.get_products()
    raw_list = raw if isinstance(raw, list) else raw.get("data", [])
    
    # filter if query param 'ids' passed
    ids_param = request.GET.get("ids")
    if ids_param:
        target_ids = [x.strip() for x in ids_param.split(",") if x.strip()]
        filtered = [item for item in raw_list if str(item.get("id")) in target_ids or str(item.get("name")).lower() in [t.lower() for t in target_ids]]
        return JsonResponse({"count": len(filtered), "items": filtered})
    
    return JsonResponse({"total": len(raw_list), "sample": raw_list[:20]})


@csrf_exempt
def trigger_remap_catalog(request):
    token = request.GET.get("token") or request.POST.get("token") or request.headers.get("X-Remap-Token")
    expected_token = getattr(settings, "GITHUB_WEBHOOK_SECRET", "")
    is_authorized = (
        (request.user.is_authenticated and request.user.is_superuser)
        or bool(expected_token and token and hmac.compare_digest(str(token), str(expected_token)))
    )
    if not is_authorized:
        return JsonResponse({"detail": "Authentication required."}, status=403)
    from django.core.cache import cache

    # Rebrand products with authentic images and Raqamiyat hallmark badge
    rebrand = request.GET.get("rebrand") == "1" or request.POST.get("rebrand") == "1"
    if rebrand:
        q_filter = request.GET.get("q") or request.POST.get("q")
        force_flag = request.GET.get("force") != "0"
        def _bg_rebrand():
            try:
                from django.core.management import call_command
                kwargs = {"force": force_flag}
                if q_filter:
                    kwargs["query"] = q_filter
                call_command("cache_product_images", **kwargs)
                cache.delete("home_page_ctx_v2_global")
                cache.delete("home_page_ctx_v2")
            except Exception as e:
                import logging
                logging.getLogger(__name__).error(f"Async rebrand error: {e}")
        threading.Thread(target=_bg_rebrand, daemon=True).start()
        return JsonResponse({"status": "accepted", "message": "Rebranding started in background thread."})

    is_async = request.GET.get("async") == "1" or request.POST.get("async") == "1"
    do_sync = request.GET.get("sync") == "1" or request.POST.get("sync") == "1"

    if is_async:
        def _bg_remap():
            try:
                from django.core.management import call_command
                call_command("remap_alkasr_catalog", sync=do_sync)
            except Exception as e:
                import logging
                logging.getLogger(__name__).error(f"Async remap error: {e}")
        threading.Thread(target=_bg_remap, daemon=True).start()
        return JsonResponse({"status": "accepted", "message": "Remap started in background thread."})

    from django.core.management import call_command
    import io
    out = io.StringIO()
    try:
        call_command("remap_alkasr_catalog", sync=do_sync, stdout=out)
        return JsonResponse({"status": "ok", "output": out.getvalue()[:3000]})
    except Exception as e:
        return JsonResponse({"status": "error", "error": str(e)}, status=500)


def platform_logo_view(request, variant="horizontal"):
    """
    Directly serves the official Raqamiyat platform logo.
    Guaranteed 200 OK without relying on Nginx static volume collections.
    Supports:
      - variant='png' / /logo.png / /static/site/img/logo.png (ShamCash official transparent PNG)
      - variant='icon' / /static/site/img/logo-icon.png (R circuit emblem PNG)
      - variant='favicon' / /favicon.ico
      - variant='square' or ?type=square / /logo-square.jpg
      - variant='horizontal' / /logo.jpg / /logo-horizontal.jpg
    """
    import os
    from django.conf import settings
    from django.http import HttpResponse, Http404

    req_type = request.GET.get("type", "").lower()
    if variant == "png" or req_type == "png":
        filename = "logo.png"
        content_type = "image/png"
    elif variant == "icon" or req_type == "icon":
        filename = "logo-icon.png"
        content_type = "image/png"
    elif variant == "favicon":
        filename = "favicon.ico"
        content_type = "image/x-icon"
    elif variant == "square" or req_type == "square":
        filename = "raqamiyat_logo_square.jpg"
        content_type = "image/jpeg"
    else:
        filename = "raqamiyat_logo_horizontal.jpg"
        content_type = "image/jpeg"

    candidate_paths = [
        os.path.join(settings.BASE_DIR, "apps", "site", "static", "site", "img", filename),
        os.path.join(settings.BASE_DIR, "media", filename),
        os.path.join(settings.BASE_DIR, "staticfiles", "site", "img", filename),
        os.path.join("/var/www/staticfiles/site/img", filename),
        os.path.join("/app/apps/site/static/site/img", filename),
    ]

    for p in candidate_paths:
        if os.path.isfile(p):
            try:
                with open(p, "rb") as f:
                    content = f.read()
                resp = HttpResponse(content, content_type=content_type)
                resp["Cache-Control"] = "public, max-age=300, must-revalidate"
                resp["Access-Control-Allow-Origin"] = "*"
                return resp
            except Exception:
                pass

    raise Http404("Logo file not found")


from apps.common.auto_deploy import github_auto_deploy_view

urlpatterns = [
    path("robots.txt", robots_txt),
    path("sitemap.xml", sitemap_xml_view, name="sitemap_xml"),
    path("favicon.ico", platform_logo_view, {"variant": "favicon"}, name="platform_favicon"),
    path("logo/", platform_logo_view, {"variant": "png"}, name="platform_logo_default"),
    path("logo.jpg", platform_logo_view, {"variant": "square"}, name="platform_logo_jpg"),
    path("logo.png", platform_logo_view, {"variant": "png"}, name="platform_logo_png"),
    path("logo-horizontal.jpg", platform_logo_view, {"variant": "horizontal"}, name="platform_logo_horizontal"),
    path("logo-square.jpg", platform_logo_view, {"variant": "square"}, name="platform_logo_square"),
    path("raqamiyat-logo.jpg", platform_logo_view, {"variant": "square"}, name="platform_logo_alt"),
    path("static/site/img/logo.png", platform_logo_view, {"variant": "png"}, name="static_logo_png_fallback"),
    path("static/site/img/logo-icon.png", platform_logo_view, {"variant": "icon"}, name="static_logo_icon_fallback"),
    path("static/site/img/raqamiyat_logo_official.jpg", platform_logo_view, {"variant": "horizontal"}, name="static_official_logo_fallback"),
    path("static/site/img/raqamiyat_logo_horizontal.jpg", platform_logo_view, {"variant": "horizontal"}, name="static_horizontal_logo_fallback"),
    path("static/site/img/raqamiyat_logo_square.jpg", platform_logo_view, {"variant": "square"}, name="static_square_logo_fallback"),
    path("api/version/", version_view, name="version_view"),
    path("api/debug-products/", debug_provider_products, name="debug_provider_products"),
    path("api/alkasr-raw/", alkasr_raw_products, name="alkasr_raw_products"),
    path("api/trigger-remap/", trigger_remap_catalog, name="trigger_remap_catalog"),
    path("api/deploy-webhook/<str:secret_token>/", deploy_webhook, name="deploy_webhook"),
    path("api/github-auto-deploy/", github_auto_deploy_view, name="github_auto_deploy"),
    path("", include("apps.site.urls")),

    path("support/", include("apps.support.urls")),
    path("admin/", admin.site.urls),
    path("api/health/", health),
    path("api/auth/register/", RegisterView.as_view(), name="register"),
    path("api/auth/login/", LoginView.as_view(), name="login"),
    path("api/auth/token/refresh/", TokenRefreshView.as_view(), name="token_refresh"),
    path("api/", include(router.urls)),
    path('accounts/', include('allauth.urls')),
    path("media/<path:path>", protected_media, name="protected_media"),
]


handler404 = "apps.site.seo_views.custom_404_view"
handler500 = "apps.site.seo_views.custom_500_view"
