import json
import logging
from datetime import timedelta
from decimal import Decimal

from django.conf import settings
from django.contrib.auth import authenticate, get_user_model, login
from django.contrib.auth.tokens import default_token_generator
from django.core.cache import cache
from django.db import models, transaction
from django.db.models import Count, Q
from django.http import JsonResponse
from django.urls import reverse
from django.utils import timezone
from django.views.decorators.csrf import csrf_exempt

from apps.accounts.models import KYCRequest, OTPToken
from apps.catalog.models import Category, Product, ProductReview, ProductVariant
from apps.common.models import Currency, SiteAnnouncement, SocialMediaLink, Testimonial
from apps.common.tenant_utils import bypass_tenant_filter
from apps.notifications.models import AppBroadcastNotification, Notification
from apps.orders.models import Coupon, Order, OrderItem, OrderLog

logger = logging.getLogger(__name__)


def _serialize_product_card(request, p, syp_buy_rate):
    from apps.site.views import _resolve_abs_app_url

    variants_list = []
    first_sku = str(p.id)[:8].upper()
    for idx, v in enumerate(p.variants.all()):
        if not getattr(v, "is_active", True) or getattr(v, "is_temporarily_disabled", False):
            continue
        if idx == 0 and getattr(v, "sku", None):
            first_sku = v.sku
        v_price = float(v.price) if v.price else 0.0
        variants_list.append({
            "id": str(v.id),
            "name": v.name,
            "sku": getattr(v, "sku", "") or "",
            "price": v_price,
            "price_syp": round(v_price * syp_buy_rate, 0),
            "is_active": True,
        })

    p_price = float(p.base_price) if getattr(p, "base_price", None) else (variants_list[0]["price"] if variants_list else 0.0)
    schema_fields = []
    if isinstance(getattr(p, "form_schema", None), dict) and isinstance(p.form_schema.get("fields"), list):
        for f in p.form_schema.get("fields"):
            if isinstance(f, dict):
                schema_fields.append({
                    "name": str(f.get("name") or f.get("id") or f.get("label") or "note"),
                    "label": str(f.get("label") or f.get("name") or "البيانات المطلوبة"),
                    "type": str(f.get("type") or "text"),
                    "placeholder": str(f.get("placeholder") or ""),
                    "required": bool(f.get("required", False)),
                    "options": f.get("options") if isinstance(f.get("options"), list) else [],
                })

    rating_stats = getattr(p, "_rating_stats", None) or {}
    return {
        "id": str(p.id),
        "name": p.name,
        "code": first_sku,
        "description": p.description or "",
        "instructions": getattr(p, "instructions", "") or "",
        "category_id": str(p.category_id) if p.category_id else "",
        "category_name": p.category.name if p.category else "متجر رقميات",
        "image": _resolve_abs_app_url(request, p.image.url) if p.image else "",
        "price": p_price,
        "price_syp": round(p_price * syp_buy_rate, 0),
        "product_type": getattr(p, "product_type", "digital"),
        "is_featured": bool(getattr(p, "is_featured", False)),
        "is_sale": bool(getattr(p, "is_sale", False)),
        "is_out_of_stock": bool(getattr(p, "is_out_of_stock", False)),
        "delivery_time_display": getattr(p, "delivery_time_display", "") or "شحن وتوصيل سريع",
        "avg_rating": float(rating_stats.get("avg_rating", 0.0)),
        "reviews_count": int(rating_stats.get("reviews_count", 0)),
        "form_fields": schema_fields,
        "variants": variants_list,
    }


def _normalize_digits(raw):
    text = str(raw or "").strip()
    if not text:
        return ""
    arabic_map = str.maketrans("٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹", "01234567890123456789")
    return text.translate(arabic_map)


def _parse_json_body(request):
    try:
        if request.body:
            return json.loads(request.body.decode("utf-8"))
    except Exception:
        pass
    return request.POST.dict() if hasattr(request.POST, "dict") else {}


def api_app_otp_fill_redirect(request):
    """
    Lightweight mobile landing page linked from OTP emails so a customer in Gmail
    can tap once to copy the 6-digit code OR launch Raqamiyat App with the code pre-filled.
    """
    import html as _html
    from django.http import HttpResponse

    raw_code = _normalize_digits(request.GET.get("code", ""))
    code = "".join(ch for ch in raw_code if ch.isdigit())[:6]
    safe_code = _html.escape(code)
    deep_link = f"raqamiyat://otp?code={safe_code}" if code else "raqamiyat://open"
    html_body = f"""<!DOCTYPE html>
<html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>رمز التحقق — رقميات</title>
<style>body{{margin:0;background:#07090e;color:#f5f7fa;font-family:-apple-system,Tahoma,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;padding:20px;box-sizing:border-box}}
.card{{max-width:400px;width:100%;background:#161923;border:1px solid #262a38;border-radius:24px;padding:28px;text-align:center}}
.code{{font-size:36px;font-weight:900;letter-spacing:8px;background:#07090e;padding:14px 20px;border-radius:16px;margin:16px 0;color:#47a3ff;font-family:monospace;user-select:all}}
.btn{{display:block;width:100%;padding:14px;border:0;border-radius:50px;background:#0a84ff;color:#fff;font-size:15px;font-weight:700;text-decoration:none;margin-top:12px;cursor:pointer;box-sizing:border-box}}
.btn2{{background:#202432;color:#f5f7fa}}</style></head>
<body><div class="card">
<h2 style="margin:0 0 8px">رمز التحقق من رقميات</h2>
<p style="color:#a7b0c0;font-size:14px;margin:0">اضغط لنسخ الرمز أو فتح التطبيق وإدخاله مباشرة:</p>
<div class="code" id="otpCode">{safe_code}</div>
<button class="btn" onclick="copyOtp()">نسخ الرمز</button>
<a class="btn btn2" href="{deep_link}">فتح التطبيق وتعبئة الرمز تلقائياً</a>
<p id="copiedMsg" style="color:#30d158;font-size:13px;display:none;margin-top:10px">تم نسخ الرمز بنجاح!</p>
</div>
<script>
function copyOtp(){{var c=document.getElementById('otpCode').innerText;if(navigator.clipboard){{navigator.clipboard.writeText(c);}}document.getElementById('copiedMsg').style.display='block';}}
setTimeout(function(){{window.location.href="{deep_link}";}},250);
</script></body></html>"""
    return HttpResponse(html_body)


def _build_dynamic_home_banners(
    store=None,
    live_gateways=None,
    offer_products=None,
    featured_products=None,
    latest_products=None,
):
    import random
    from apps.common.models import SiteAnnouncement

    live_gateways = live_gateways or []
    offer_products = offer_products or []
    featured_products = featured_products or []
    latest_products = latest_products or []
    store_filter = {"store": store} if store else {"store__isnull": True}

    all_showcase = [p for p in (featured_products + offer_products + latest_products) if isinstance(p, dict) and p.get("image")]
    active_gw_names = [
        g.get("name") for g in live_gateways
        if g.get("type") in ("gateway", "api_gateway") and not g.get("is_unavailable") and g.get("name")
    ]
    gw_summary = " • ".join(active_gw_names[:4]) if active_gw_names else "محفظة رقميات"

    custom_banners = []
    try:
        anns = list(SiteAnnouncement.all_objects.filter(is_active=True, **store_filter).order_by("-created_at")[:6])
        for idx, ann in enumerate(anns):
            raw_text = str(getattr(ann, "text", "") or "").strip()
            if not raw_text:
                continue
            if "|" in raw_text:
                parts = [p.strip() for p in raw_text.split("|", 1)]
                b_title = parts[0] or "إعلان رقميات"
                b_sub = parts[1] if len(parts) > 1 else ""
            elif "\n" in raw_text:
                parts = [p.strip() for p in raw_text.split("\n", 1)]
                b_title = parts[0] or "إعلان رقميات"
                b_sub = parts[1] if len(parts) > 1 else ""
            else:
                b_title = raw_text
                b_sub = "عرض وميزة حصرية من إدارة رقميات — اضغط لاستعراض التفاصيل الآن."

            raw_link = str(getattr(ann, "link", "") or "").strip()
            a_type, a_target, cta = "catalog", "all", "استكشف العرض"
            lower_link = raw_link.lower()
            if raw_link:
                if "/wallet" in lower_link or "deposit" in lower_link:
                    a_type, a_target, cta = "wallet", "", "افتح المحفظة"
                elif "/catalog/" in lower_link:
                    pid = raw_link.rstrip("/").split("/")[-1]
                    a_type, a_target, cta = "product", pid, "عرض المنتج"
                elif "support" in lower_link or "chat" in lower_link:
                    a_type, a_target, cta = "support", "", "تواصل معنا"
                elif raw_link.startswith("http"):
                    a_type, a_target, cta = "web", raw_link, "افتح الرابط"

            img = all_showcase[idx % len(all_showcase)]["image"] if all_showcase else ""
            custom_banners.append({
                "id": f"ann_{ann.id}",
                "tag": "إعلان خاص من الإدارة",
                "title": b_title,
                "subtitle": b_sub,
                "cta_label": cta,
                "image_url": img,
                "action_type": a_type,
                "action_target": a_target,
            })
    except Exception:
        pass

    offer_pick = random.choice(offer_products) if offer_products else None
    feat_pick = random.choice(featured_products) if featured_products else None
    latest_pick = random.choice(latest_products) if latest_products else None

    default_pool = [
        {
            "id": f"promo_aleppo_delivery_{random.randint(100, 999)}",
            "tag": "توصيل بنفس اليوم",
            "title": "في حلب؟ طلبك يصلك مجاناً بنفس اليوم!",
            "subtitle": "نجهّز جهازك بسرعة ونسلمه لباب بيتك مجاناً داخل حلب، مع شحن موثوق لجميع المحافظات السورية.",
            "cta_label": "اطلب الآن",
            "image_url": (feat_pick or {}).get("image") or (all_showcase[0]["image"] if all_showcase else ""),
            "action_type": "catalog",
            "action_target": "all",
        },
        {
            "id": f"promo_warranty_{random.randint(100, 999)}",
            "tag": "ضمان رقميات",
            "title": "أجهزة أصلية مفحوصة ومضمونة 100%",
            "subtitle": "كل هاتف ولابتوب وإكسسوار يخرج من رقميات يحمل ضماناً حقيقياً يريح بالك من اللحظة الأولى.",
            "cta_label": "تصفح الأجهزة",
            "image_url": (latest_pick or {}).get("image") or (all_showcase[1 % len(all_showcase)]["image"] if all_showcase else ""),
            "action_type": "catalog",
            "action_target": "in_stock",
        },
        {
            "id": f"promo_gateways_{random.randint(100, 999)}",
            "tag": "دفع وشحن مرن",
            "title": "ادفع بالطريقة التي تناسبك وبأعلى أمان",
            "subtitle": f"شحن ودفع مريح عبر {gw_summary} أو رصيد محفظتك بمتابعة فورية لكل خطوة.",
            "cta_label": "استعرض المحفظة",
            "image_url": (all_showcase[2 % len(all_showcase)]["image"] if all_showcase else ""),
            "action_type": "wallet",
            "action_target": "",
        },
        {
            "id": f"promo_accessories_{random.randint(100, 999)}",
            "tag": "عناية بجهازك",
            "title": "شواحن PD أصلية وسماعات تحمي بطاريتك",
            "subtitle": "لا تخاطر بجهازك بشواحن غير مضمونة — اختر إكسسوارات أصلية تدوم طويلاً وبسعر مناسب.",
            "cta_label": "اكتشف الإكسسوارات",
            "image_url": (all_showcase[3 % len(all_showcase)]["image"] if all_showcase else ""),
            "action_type": "categories",
            "action_target": "",
        },
        {
            "id": f"promo_live_help_{random.randint(100, 999)}",
            "tag": "استشارة مجانية",
            "title": "محتار بين جهازين؟ اسأل فريق رقميات مباشرة",
            "subtitle": "فريقنا يساعدك في الدردشة المباشرة لاختيار الجهاز والمواصفات الأنسب لميزانيتك قبل الشراء.",
            "cta_label": "ابدأ المحادثة",
            "image_url": (feat_pick or {}).get("image") or (all_showcase[0]["image"] if all_showcase else ""),
            "action_type": "support",
            "action_target": "",
        },
        {
            "id": f"promo_direct_buy_{random.randint(100, 999)}",
            "tag": "تسوّق بلمسة",
            "title": "شراء مباشر خلال ثوانٍ أو أضف لسلتك بمرونة",
            "subtitle": "اطلب ما تحتاجه فوراً مع تحديد موقعك بدقة للمندوب ومتابعة حالة الطلب لحظة بلحظة.",
            "cta_label": "ابدأ التسوق",
            "image_url": (latest_pick or {}).get("image") or (all_showcase[0]["image"] if all_showcase else ""),
            "action_type": "catalog",
            "action_target": "all",
        },
    ]

    if offer_pick:
        default_pool.append({
            "id": f"promo_offer_{offer_pick['id']}",
            "tag": "عرض ساخن الآن",
            "title": str(offer_pick.get("name") or "عرض حصري من رقميات"),
            "subtitle": "سعر مخفض لفترة محدودة — اطلبه الآن قبل نفاد الكمية المتوفرة!",
            "cta_label": "شاهد العرض",
            "image_url": offer_pick.get("image") or "",
            "action_type": "product",
            "action_target": offer_pick["id"],
        })
    if feat_pick:
        default_pool.append({
            "id": f"promo_featured_{feat_pick['id']}",
            "tag": "اختيار رقميات",
            "title": str(feat_pick.get("name") or "جهاز مختار بعناية"),
            "subtitle": "من أكثر الأجهزة إقبالاً وثقةً لدى عملائنا — اكتشف مواصفاته وسعره الآن.",
            "cta_label": "اكتشف الجهاز",
            "image_url": feat_pick.get("image") or "",
            "action_type": "product",
            "action_target": feat_pick["id"],
        })

    random.shuffle(default_pool)
    merged = custom_banners + default_pool
    return merged[:6]


def api_app_home_feed(request):
    """
    Comprehensive Native Home Feed for Raqamiyat Android App:
    Returns dynamic banners/announcements, categories with counts, featured products,
    special offers, best-selling products (computed from real OrderItems), digital products,
    latest arrivals, live SYP exchange rate, and active payment gateways.
    """
    from apps.site.views import (
        _build_app_gateways_payload,
        _get_app_syp_currency_and_rates,
        _get_app_user,
        _resolve_abs_app_url,
    )

    from apps.accounts.models import KYCSettings
    store = getattr(request, "store", None)
    store_key = str(store.id) if store else "main"
    user = _get_app_user(request)
    # Always build gateways, shipping rates & quick amounts live (never stale-cached)
    _, syp_buy_rate, syp_sell_rate = _get_app_syp_currency_and_rates(store)
    live_gateways = _build_app_gateways_payload(request, user=user if (user and user.is_authenticated) else None)
    kyc_cfg = KYCSettings.get_settings()
    live_shipping_govs = kyc_cfg.get_shipping_rates(syp_rate=syp_buy_rate)
    live_quick_amounts = kyc_cfg.get_quick_amounts()
    quick_usd = [str(v) for v in (live_quick_amounts.get("USD") or [5, 10, 20, 50, 100])]
    quick_syp = [str(v) for v in (live_quick_amounts.get("SYP") or [10000, 25000, 50000, 100000])]
    active_gw_names = [g["name"] for g in live_gateways if g.get("type") in ("gateway", "api_gateway") and not g.get("is_unavailable")]
    dynamic_gw_banner_title = " • ".join(active_gw_names[:4]) if active_gw_names else "محفظة رقميات الفورية"

    from django.db.models import Avg
    live_social_links = _build_social_links_payload()
    live_platform_reviews = _build_platform_reviews_payload()
    live_legal_meta = _build_legal_meta_dict(social_links=live_social_links)

    cache_key = f"api_app_home_feed_v7_{store_key}"
    cached = cache.get(cache_key)
    if cached and request.GET.get("nocache") != "1":
        fresh_payload = dict(cached)
        fresh_payload["gateways"] = live_gateways
        fresh_payload["shipping_governorates"] = live_shipping_govs
        fresh_payload["quick_amounts"] = live_quick_amounts
        fresh_payload["quick_amounts_usd"] = quick_usd
        fresh_payload["quick_amounts_syp"] = quick_syp
        fresh_payload["social_links"] = live_social_links
        fresh_payload["platform_reviews"] = live_platform_reviews
        fresh_payload["legal_meta"] = live_legal_meta
        fresh_payload["banners"] = _build_dynamic_home_banners(
            store=store,
            live_gateways=live_gateways,
            offer_products=cached.get("offer_products", []),
            featured_products=cached.get("featured_products", []),
            latest_products=cached.get("latest_products", []),
        )
        return JsonResponse(fresh_payload)

    store_filter = {"store": store} if store else {"store__isnull": True}

    base_prods = list(
        Product.all_objects.filter(
            is_active=True,
            is_publicly_visible=True,
            **store_filter,
        )
        .select_related("category")
        .prefetch_related("variants")
        .order_by("sort_order", "-created_at")
    )

    ratings_map = {}
    try:
        for row in (
            ProductReview.objects.filter(status=ProductReview.Status.APPROVED)
            .values("product_id")
            .annotate(avg_r=Avg("rating"), cnt=Count("id"))
        ):
            ratings_map[str(row["product_id"])] = {
                "avg_rating": round(float(row["avg_r"] or 0.0), 1),
                "reviews_count": int(row["cnt"] or 0),
            }
    except Exception:
        pass

    # Filter products that have valid price or variants
    serialized_all = []
    prod_by_id = {}
    cat_counts = {}
    for p in base_prods:
        setattr(p, "_rating_stats", ratings_map.get(str(p.id), {}))
        item = _serialize_product_card(request, p, syp_buy_rate)
        if item["price"] <= 0 and not item["variants"]:
            continue
        serialized_all.append(item)
        prod_by_id[item["id"]] = item
        cid = item["category_id"]
        if cid:
            cat_counts[cid] = cat_counts.get(cid, 0) + 1

    cats_qs = Category.all_objects.filter(
        is_active=True,
        is_publicly_visible=True,
        **store_filter,
    ).order_by("sort_order", "name")

    categories_out = []
    for c in cats_qs:
        cnt = cat_counts.get(str(c.id), 0)
        if cnt <= 0:
            continue
        categories_out.append({
            "id": str(c.id),
            "name": c.name,
            "image": _resolve_abs_app_url(request, c.image.url) if c.image else "",
            "is_featured": bool(getattr(c, "is_featured", False)),
            "product_count": cnt,
        })

    featured_list = [x for x in serialized_all if x["is_featured"] and not x["is_out_of_stock"]][:10]
    if len(featured_list) < 6:
        seen_f = {x["id"] for x in featured_list}
        for x in serialized_all:
            if x["id"] not in seen_f and not x["is_out_of_stock"]:
                featured_list.append(x)
                seen_f.add(x["id"])
            if len(featured_list) >= 8:
                break

    offers_list = [x for x in serialized_all if x["is_sale"] and not x["is_out_of_stock"]][:8]
    if len(offers_list) < 4:
        seen_o = {x["id"] for x in offers_list}
        for x in serialized_all:
            if x["id"] not in seen_o and not x["is_out_of_stock"]:
                offers_list.append(x)
                seen_o.add(x["id"])
            if len(offers_list) >= 6:
                break

    # Real Best Sellers by completed/paid OrderItem count
    best_sellers = []
    try:
        top_rows = (
            OrderItem.objects.filter(variant__product__is_active=True)
            .values("variant__product_id")
            .annotate(total_sold=Count("id"))
            .order_by("-total_sold")[:10]
        )
        for row in top_rows:
            pid = str(row["variant__product_id"])
            if pid in prod_by_id and not prod_by_id[pid]["is_out_of_stock"]:
                best_sellers.append(prod_by_id[pid])
    except Exception:
        pass
    if len(best_sellers) < 6:
        seen_b = {x["id"] for x in best_sellers}
        for x in serialized_all:
            if x["id"] not in seen_b and not x["is_out_of_stock"]:
                best_sellers.append(x)
                seen_b.add(x["id"])
            if len(best_sellers) >= 8:
                break

    digital_list = [x for x in serialized_all if x["product_type"] == "digital" and not x["is_out_of_stock"]][:12]
    latest_sorted = sorted(
        base_prods,
        key=lambda obj: obj.created_at.timestamp() if getattr(obj, "created_at", None) else 0,
        reverse=True,
    )
    latest_list = []
    for p in latest_sorted:
        pid = str(p.id)
        if pid in prod_by_id:
            latest_list.append(prod_by_id[pid])
        if len(latest_list) >= 12:
            break

    banners_out = _build_dynamic_home_banners(
        store=store,
        live_gateways=live_gateways,
        offer_products=offers_list,
        featured_products=featured_list,
        latest_products=latest_list,
    )

    gateways = live_gateways

    payload = {
        "status": "success",
        "syp_rate": syp_buy_rate,
        "syp_buy_rate": syp_buy_rate,
        "syp_sell_rate": syp_sell_rate,
        "banners": banners_out,
        "categories": categories_out,
        "featured_products": featured_list,
        "offer_products": offers_list,
        "best_sellers": best_sellers,
        "digital_products": digital_list,
        "latest_products": latest_list,
        "all_products": serialized_all,
        "gateways": gateways,
        "shipping_governorates": live_shipping_govs,
        "quick_amounts": live_quick_amounts,
        "quick_amounts_usd": quick_usd,
        "quick_amounts_syp": quick_syp,
        "social_links": live_social_links,
        "platform_reviews": live_platform_reviews,
        "legal_meta": live_legal_meta,
    }
    cache.set(cache_key, payload, 120)
    return JsonResponse(payload)


def _send_password_reset_otp_and_link_email(request, user, otp_token, active_store=None):
    import threading
    from urllib.parse import urljoin
    from apps.site.views import send_brevo_email
    from apps.common.email_templates import build_raqamiyat_email_html

    store_name = active_store.name if active_store else "رقميات"
    store_brand = active_store.name if active_store else "رقميات | RAQAMIYAT"
    base_url = f"{request.scheme}://{request.get_host()}" if active_store else settings.SITE_URL
    token = default_token_generator.make_token(user)
    reset_url = urljoin(base_url, reverse("site_reset_password")) + f"?token={token}&uid={user.id}"
    subject = f"{otp_token.code} — رمز استعادة كلمة المرور | {store_name}"
    json_ld = (
        f'<script type="application/ld+json">{{"@context":"http://schema.org","@type":"EmailMessage",'
        f'"description":"رمز استعادة كلمة المرور في {store_name} هو {otp_token.code}"}}</script>'
    )
    html_content = build_raqamiyat_email_html(
        brand_title=store_brand,
        store_name=store_name,
        badge_text="استعادة الحساب",
        heading="رمز استعادة كلمة المرور",
        greeting_name=user.display_name or user.get_full_name() or "",
        intro_html="أدخل رمز الاستعادة التالي داخل تطبيق رقميات لتعيين كلمة مرور جديدة بأمان:",
        otp_code=otp_token.code,
        otp_label="رمز استعادة كلمة المرور (6 أرقام)",
        cta_text="أو تعيين كلمة المرور عبر المتصفح",
        cta_url=reset_url,
        preheader=f"رمز استعادة كلمة المرور الخاص بك: {otp_token.code} — صالح لمدة 10 دقائق",
        json_ld_script=json_ld,
    )
    text_content = (
        f"مرحباً {user.display_name}،\n\n"
        f"رمز استعادة كلمة المرور في {store_name}:\n\n"
        f"Verification code: {otp_token.code}\n\n"
        f"صالح لمدة 10 دقائق فقط.\n"
        f"أو عبر المتصفح: {reset_url}"
    )
    threading.Thread(
        target=send_brevo_email,
        kwargs={
            "to_email": user.email,
            "to_name": user.get_full_name() or user.display_name or user.email,
            "subject": subject,
            "html_content": html_content,
            "text_content": text_content,
            "store": active_store,
        },
        daemon=True,
    ).start()
    return True


@csrf_exempt
def api_app_auth_register(request):
    """
    Native Android Registration endpoint integrated with Raqamiyat's exact User, Wallet,
    and mandatory Email OTP verification pipeline.
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    from apps.site.forms import RegisterForm, normalize_and_validate_international_phone
    from apps.site.views import _issue_app_auth_token, v3_generate_otp, v3_send_otp_email
    from apps.wallets.services import get_or_create_wallet

    data = _parse_json_body(request)
    raw_first = str(data.get("first_name") or "").strip()
    raw_last = str(data.get("last_name") or "").strip()
    raw_email = str(data.get("email") or "").strip().lower()
    raw_country = str(data.get("phone_country") or "SY").strip().upper()
    raw_phone_in = _normalize_digits(data.get("phone")).replace(" ", "").replace("-", "")
    raw_pw = str(data.get("password") or "")
    raw_confirm = str(data.get("confirm_password") or raw_pw)

    try:
        normalized_phone = normalize_and_validate_international_phone(
            raw_phone_in,
            country_code=raw_country,
            required=True,
        )
    except ValueError as phone_err:
        return JsonResponse({"status": "error", "message": str(phone_err)}, status=400)

    UserModel = get_user_model()
    store = getattr(request, "store", None)
    store_filter = {"store": store} if store else {"store__isnull": True}

    # Ensure legacy blank-string phone records never block registrations
    with bypass_tenant_filter():
        UserModel.all_objects.filter(phone="").update(phone=None)
        existing_unverified = (
            UserModel.all_objects.filter(email__iexact=raw_email, email_verified=False, **store_filter).first()
            if raw_email
            else None
        )

    # If user previously started registration for this email in the app/web and never completed OTP,
    # resume smoothly by updating their details and sending a fresh 6-digit OTP code.
    if existing_unverified is not None:
        has_orders = Order.all_objects.filter(customer=existing_unverified).exists()
        existing_wallet = get_or_create_wallet(existing_unverified)
        has_balance = (existing_wallet.available_balance or Decimal("0")) > Decimal("0")
        if not has_orders and not has_balance:
            if len(raw_first) < 2:
                return JsonResponse({"status": "error", "message": "يرجى إدخال الاسم الأول (حرفان على الأقل)."}, status=400)
            if len(raw_last) < 2:
                return JsonResponse({"status": "error", "message": "يرجى إدخال الاسم الأخير / الكنية (حرفان على الأقل)."}, status=400)
            if len(raw_pw) < 8:
                return JsonResponse({"status": "error", "message": "كلمة المرور قصيرة جداً، يجب ألا تقل عن 8 خانات."}, status=400)
            if raw_pw != raw_confirm:
                return JsonResponse({"status": "error", "message": "كلمتا المرور غير متطابقتين."}, status=400)
            with bypass_tenant_filter():
                phone_clash = UserModel.all_objects.filter(phone=normalized_phone, **store_filter).exclude(pk=existing_unverified.pk).exists()
            if phone_clash:
                return JsonResponse({"status": "error", "message": "رقم الهاتف هذا مسجل مسبقاً."}, status=400)

            existing_unverified.first_name = raw_first[:150]
            existing_unverified.last_name = raw_last[:150]
            existing_unverified.phone = normalized_phone
            existing_unverified.set_password(raw_pw)
            existing_unverified.save()

            otp = v3_generate_otp(existing_unverified, OTPToken.Purpose.REGISTRATION)
            v3_send_otp_email(existing_unverified, otp)
            return JsonResponse({
                "status": "success",
                "requires_otp": True,
                "is_authenticated": False,
                "pending_uid": str(existing_unverified.id),
                "email": existing_unverified.email,
                "purpose": OTPToken.Purpose.REGISTRATION,
                "message": f"تم إرسال رمز التحقق المكون من 6 أرقام إلى بريدك الإلكتروني ({existing_unverified.email}).",
            })

    form_input = {
        "first_name": raw_first,
        "last_name": raw_last,
        "email": raw_email,
        "phone_country": raw_country,
        "phone": normalized_phone,
        "password": raw_pw,
        "confirm_password": raw_confirm,
    }

    form = RegisterForm(form_input)
    if not form.is_valid():
        errors = []
        for _, field_errs in form.errors.items():
            for e in field_errs:
                if e not in errors:
                    errors.append(str(e))
        return JsonResponse({
            "status": "error",
            "message": " | ".join(errors) if errors else "يرجى التحقق من البيانات المدخلة.",
        }, status=400)

    try:
        with transaction.atomic():
            cleaned_phone = form.cleaned_data.get("phone") or None
            user = UserModel.objects.create_user(
                email=form.cleaned_data["email"],
                password=form.cleaned_data["password"],
                phone=cleaned_phone,
                first_name=form.cleaned_data["first_name"],
                last_name=form.cleaned_data["last_name"],
                store=store,
                email_verified=False,
            )
            wallet = get_or_create_wallet(user)
            pref_curr = str(data.get("preferred_currency") or "USD").strip().upper()
            curr_obj = Currency.all_objects.filter(code=pref_curr, is_active=True).first()
            if curr_obj and wallet.currency_id != curr_obj.id:
                wallet.currency = curr_obj
                wallet.save(update_fields=["currency"])

            if getattr(user, "otp_exempt", False):
                user.backend = "apps.stores.auth_backend.TenantModelBackend"
                login(request, user, backend="apps.stores.auth_backend.TenantModelBackend")
                return JsonResponse({
                    "status": "success",
                    "requires_otp": False,
                    "is_authenticated": True,
                    "app_auth_token": _issue_app_auth_token(user),
                    "message": "تم إنشاء حسابك وتسجيل دخولك بنجاح!",
                })

            otp = v3_generate_otp(user, OTPToken.Purpose.REGISTRATION)
            v3_send_otp_email(user, otp)
            return JsonResponse({
                "status": "success",
                "requires_otp": True,
                "is_authenticated": False,
                "pending_uid": str(user.id),
                "email": user.email,
                "purpose": OTPToken.Purpose.REGISTRATION,
                "message": f"تم إنشاء حسابك وإرسال رمز التحقق (6 أرقام) إلى {user.email}.",
            })
    except Exception as exc:
        logger.exception("Native register error: %s", exc)
        return JsonResponse({"status": "error", "message": "تعذر إنشاء الحساب، يرجى التحقق من البيانات والمحاولة مجدداً."}, status=400)


@csrf_exempt
def api_app_auth_verify_otp(request):
    """
    Verifies or resends Email OTP for Registration or Login inside the Native Android App.
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    from apps.site.views import (
        _get_app_syp_currency_and_rates,
        _is_app_admin,
        _issue_app_auth_token,
        _wallet_balances_dict,
        v3_generate_otp,
        v3_send_otp_email,
        v3_verify_otp_logic,
    )
    from apps.wallets.services import get_or_create_wallet

    data = _parse_json_body(request)
    uid = str(data.get("pending_uid") or data.get("uid") or "").strip()
    email = str(data.get("email") or "").strip().lower()
    raw_purpose = str(data.get("purpose") or OTPToken.Purpose.REGISTRATION).strip().lower()
    valid_purposes = {c[0] for c in OTPToken.Purpose.choices}
    purpose = raw_purpose if raw_purpose in valid_purposes else OTPToken.Purpose.REGISTRATION
    action = str(data.get("action") or "verify").strip().lower()
    code = "".join(ch for ch in _normalize_digits(data.get("code")) if ch.isdigit())

    active_store = getattr(request, "store", None)
    store_filter = {"store": active_store} if active_store else {"store__isnull": True}

    UserModel = get_user_model()
    with bypass_tenant_filter():
        user = (
            UserModel.all_objects.filter(id=uid).first()
            if uid
            else (
                UserModel.all_objects.filter(email__iexact=email, **store_filter).first()
                or UserModel.all_objects.filter(email__iexact=email).first()
            )
        )
    if not user:
        return JsonResponse({"status": "error", "message": "الحساب غير موجود."}, status=404)

    if action == "resend":
        last_otp = OTPToken.objects.filter(user=user, purpose=purpose).order_by("-created_at").first()
        if last_otp and (timezone.now() - last_otp.created_at).total_seconds() < 25:
            rem = int(25 - (timezone.now() - last_otp.created_at).total_seconds())
            return JsonResponse({"status": "error", "message": f"يرجى الانتظار {max(1, rem)} ثانية قبل إعادة إرسال الرمز."}, status=429)
        otp = v3_generate_otp(user, purpose)
        if purpose == OTPToken.Purpose.PASSWORD_RESET:
            _send_password_reset_otp_and_link_email(request, user, otp, active_store=active_store)
            return JsonResponse({"status": "success", "message": "تمت إعادة إرسال رمز استعادة كلمة المرور إلى بريدك الإلكتروني."})
        if v3_send_otp_email(user, otp):
            return JsonResponse({"status": "success", "message": "تمت إعادة إرسال رمز التحقق إلى بريدك الإلكتروني."})
        return JsonResponse({"status": "error", "message": "تعذر إرسال الرمز حالياً، حاول بعد لحظات."}, status=400)

    if len(code) != 6:
        return JsonResponse({"status": "error", "message": "يرجى إدخال رمز التحقق المكون من 6 أرقام كاملاً."}, status=400)

    if user.otp_lockout_until and user.otp_lockout_until > timezone.now():
        return JsonResponse({"status": "error", "message": "تم إيقاف التحقق مؤقتاً لتجاوز المحاولات، حاول بعد 15 دقيقة."}, status=429)

    used_purpose = purpose
    verified = v3_verify_otp_logic(user, code, purpose)
    if not verified and purpose in (OTPToken.Purpose.REGISTRATION, OTPToken.Purpose.LOGIN):
        alt_purpose = OTPToken.Purpose.LOGIN if purpose == OTPToken.Purpose.REGISTRATION else OTPToken.Purpose.REGISTRATION
        if v3_verify_otp_logic(user, code, alt_purpose):
            verified = True
            used_purpose = alt_purpose

    if verified:
        user.otp_failed_attempts = 0
        user.otp_lockout_until = None
        user.otp_resend_count = 0
        user.email_verified = True
        user.save(update_fields=["otp_failed_attempts", "otp_lockout_until", "otp_resend_count", "email_verified"])
        try:
            from allauth.account.models import EmailAddress
            EmailAddress.objects.update_or_create(
                user=user, email=user.email, defaults={"verified": True, "primary": True}
            )
        except Exception:
            pass

        user.backend = "apps.stores.auth_backend.TenantModelBackend"
        login(request, user, backend="apps.stores.auth_backend.TenantModelBackend")
        request.session["session_scope"] = str(active_store.pk) if active_store else "main"
        request.session["last_activity"] = timezone.now().timestamp()

        wallet = get_or_create_wallet(user)
        syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(active_store)
        bal = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)
        is_admin = _is_app_admin(user, active_store)
        ok_message = (
            "تم تسجيل الدخول إلى حسابك بنجاح!"
            if used_purpose == OTPToken.Purpose.LOGIN
            else "تم تفعيل حسابك وتسجيل دخولك بنجاح!"
        )
        resp = {
            "status": "success",
            "is_authenticated": True,
            "purpose": str(used_purpose).lower(),
            "app_auth_token": _issue_app_auth_token(user),
            "username": user.username,
            "email": user.email,
            "full_name": user.display_name,
            "is_admin": is_admin,
            "message": ok_message,
        }
        resp.update(bal)
        return JsonResponse(resp)

    user.otp_failed_attempts = (user.otp_failed_attempts or 0) + 1
    if user.otp_failed_attempts >= 5:
        user.otp_lockout_until = timezone.now() + timedelta(minutes=15)
        user.otp_failed_attempts = 0
    user.save(update_fields=["otp_failed_attempts", "otp_lockout_until"])
    return JsonResponse({"status": "error", "message": "رمز التحقق غير صحيح أو منتهي الصلاحية."}, status=400)


@csrf_exempt
def api_app_auth_forgot_password(request):
    """
    Initiates native in-app password reset by sending a 6-digit PASSWORD_RESET OTP code
    (plus backup web reset link) to the user's registered email address.
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    from apps.site.views import v3_generate_otp

    data = _parse_json_body(request)
    email = str(data.get("email") or "").strip().lower()
    if not email:
        return JsonResponse({"status": "error", "message": "يرجى إدخال البريد الإلكتروني المسجل."}, status=400)

    active_store = getattr(request, "store", None)
    store_filter = {"store": active_store} if active_store else {"store__isnull": True}
    UserModel = get_user_model()
    with bypass_tenant_filter():
        user = (
            UserModel.all_objects.filter(email__iexact=email, is_active=True, **store_filter).first()
            or UserModel.all_objects.filter(email__iexact=email, is_active=True, store__isnull=True).first()
        )
    if not user:
        return JsonResponse({"status": "error", "message": "هذا البريد الإلكتروني غير مسجل لدينا."}, status=404)

    last_otp = OTPToken.objects.filter(user=user, purpose=OTPToken.Purpose.PASSWORD_RESET).order_by("-created_at").first()
    if last_otp and not last_otp.is_used and (timezone.now() - last_otp.created_at).total_seconds() < 20:
        otp = last_otp
    else:
        otp = v3_generate_otp(user, OTPToken.Purpose.PASSWORD_RESET)
        _send_password_reset_otp_and_link_email(request, user, otp, active_store=active_store)

    return JsonResponse({
        "status": "success",
        "requires_reset_otp": True,
        "pending_uid": str(user.id),
        "email": user.email,
        "purpose": OTPToken.Purpose.PASSWORD_RESET,
        "message": f"تم إرسال رمز استعادة كلمة المرور (6 أرقام) إلى بريدك الإلكتروني {user.email}.",
    })


@csrf_exempt
def api_app_auth_reset_password(request):
    """
    Completes 100% Native In-App Password Reset using the 6-digit Email OTP code,
    sets the new password, verifies email, and signs the user directly into the app.
    """
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    from apps.site.views import (
        _get_app_syp_currency_and_rates,
        _is_app_admin,
        _issue_app_auth_token,
        _wallet_balances_dict,
        v3_generate_otp,
        v3_verify_otp_logic,
    )
    from apps.wallets.services import get_or_create_wallet

    data = _parse_json_body(request)
    uid = str(data.get("pending_uid") or data.get("uid") or "").strip()
    email = str(data.get("email") or "").strip().lower()
    action = str(data.get("action") or "reset").strip().lower()
    code = "".join(ch for ch in _normalize_digits(data.get("code")) if ch.isdigit())
    new_pw = str(data.get("new_password") or data.get("password") or "")
    confirm_pw = str(data.get("confirm_password") or new_pw)

    active_store = getattr(request, "store", None)
    store_filter = {"store": active_store} if active_store else {"store__isnull": True}
    UserModel = get_user_model()
    with bypass_tenant_filter():
        user = (
            UserModel.all_objects.filter(id=uid, is_active=True).first()
            if uid
            else (
                UserModel.all_objects.filter(email__iexact=email, is_active=True, **store_filter).first()
                or UserModel.all_objects.filter(email__iexact=email, is_active=True).first()
            )
        )
    if not user:
        return JsonResponse({"status": "error", "message": "الحساب غير موجود."}, status=404)

    if action == "resend":
        last_otp = OTPToken.objects.filter(user=user, purpose=OTPToken.Purpose.PASSWORD_RESET).order_by("-created_at").first()
        if last_otp and (timezone.now() - last_otp.created_at).total_seconds() < 25:
            rem = int(25 - (timezone.now() - last_otp.created_at).total_seconds())
            return JsonResponse({"status": "error", "message": f"يرجى الانتظار {max(1, rem)} ثانية قبل إعادة إرسال الرمز."}, status=429)
        otp = v3_generate_otp(user, OTPToken.Purpose.PASSWORD_RESET)
        _send_password_reset_otp_and_link_email(request, user, otp, active_store=active_store)
        return JsonResponse({"status": "success", "message": f"تمت إعادة إرسال رمز الاستعادة إلى {user.email}."})

    if len(code) != 6:
        return JsonResponse({"status": "error", "message": "يرجى إدخال رمز الاستعادة المكون من 6 أرقام."}, status=400)
    if len(new_pw) < 8 or not new_pw.strip():
        return JsonResponse({"status": "error", "message": "كلمة المرور الجديدة يجب أن تتكون من 8 خانات على الأقل."}, status=400)
    if new_pw != confirm_pw:
        return JsonResponse({"status": "error", "message": "تأكيد كلمة المرور غير متطابق."}, status=400)

    if user.otp_lockout_until and user.otp_lockout_until > timezone.now():
        return JsonResponse({"status": "error", "message": "تم إيقاف التحقق مؤقتاً لتجاوز المحاولات، حاول بعد 15 دقيقة."}, status=429)

    if not v3_verify_otp_logic(user, code, OTPToken.Purpose.PASSWORD_RESET):
        user.otp_failed_attempts = (user.otp_failed_attempts or 0) + 1
        if user.otp_failed_attempts >= 5:
            user.otp_lockout_until = timezone.now() + timedelta(minutes=15)
            user.otp_failed_attempts = 0
        user.save(update_fields=["otp_failed_attempts", "otp_lockout_until"])
        return JsonResponse({"status": "error", "message": "رمز استعادة كلمة المرور غير صحيح أو منتهي الصلاحية."}, status=400)

    user.set_password(new_pw)
    user.otp_failed_attempts = 0
    user.otp_lockout_until = None
    user.otp_resend_count = 0
    user.email_verified = True
    user.save(update_fields=["password", "otp_failed_attempts", "otp_lockout_until", "otp_resend_count", "email_verified"])

    user.backend = "apps.stores.auth_backend.TenantModelBackend"
    login(request, user, backend="apps.stores.auth_backend.TenantModelBackend")
    request.session["session_scope"] = str(active_store.pk) if active_store else "main"
    request.session["last_activity"] = timezone.now().timestamp()

    wallet = get_or_create_wallet(user)
    syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(active_store)
    bal = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)
    is_admin = _is_app_admin(user, active_store)
    resp = {
        "status": "success",
        "is_authenticated": True,
        "app_auth_token": _issue_app_auth_token(user),
        "username": user.username,
        "email": user.email,
        "full_name": user.display_name,
        "is_admin": is_admin,
        "message": "تم تعيين كلمة المرور الجديدة وتسجيل دخولك بنجاح!",
    }
    resp.update(bal)
    return JsonResponse(resp)


@csrf_exempt
def api_app_profile(request):
    """
    GET: Returns full user profile, KYC status, tier, order stats, and wallet summary.
    POST: Updates personal details (first_name, last_name, phone).
    """
    from apps.site.views import (
        _get_app_syp_currency_and_rates,
        _get_app_user,
        _is_app_admin,
        _issue_app_auth_token,
        _wallet_balances_dict,
    )
    from apps.wallets.services import get_or_create_wallet

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً."}, status=401)

    req_store = getattr(request, "store", None)
    if request.method == "POST":
        from apps.site.forms import normalize_and_validate_international_phone

        data = _parse_json_body(request)
        first_name = str(data.get("first_name") or "").strip()
        last_name = str(data.get("last_name") or "").strip()
        phone_country = str(data.get("phone_country") or "SY").strip().upper()
        raw_phone = _normalize_digits(data.get("phone")).replace(" ", "").replace("-", "")[:32]

        update_fields = []
        if "first_name" in data:
            if len(first_name) < 2:
                return JsonResponse({"status": "error", "message": "الاسم الأول إلزامي (حرفان على الأقل)."}, status=400)
            user.first_name = first_name[:80]
            update_fields.append("first_name")
        if "last_name" in data:
            if len(last_name) < 2:
                return JsonResponse({"status": "error", "message": "الاسم الأخير (الكنية) إلزامي (حرفان على الأقل)."}, status=400)
            user.last_name = last_name[:80]
            update_fields.append("last_name")
        if "phone" in data:
            if raw_phone:
                try:
                    clean_phone = normalize_and_validate_international_phone(
                        raw_phone,
                        country_code=phone_country,
                        required=True,
                    )
                except ValueError as phone_err:
                    return JsonResponse({"status": "error", "message": str(phone_err)}, status=400)
                store_filter = {"store": req_store} if req_store else {"store__isnull": True}
                with bypass_tenant_filter():
                    if get_user_model().all_objects.filter(phone=clean_phone, **store_filter).exclude(pk=user.pk).exists():
                        return JsonResponse({"status": "error", "message": "رقم الهاتف هذا مسجل مسبقاً لحساب آخر."}, status=400)
            else:
                clean_phone = None
            user.phone = clean_phone
            update_fields.append("phone")
        if update_fields:
            user.save(update_fields=update_fields)

    wallet = get_or_create_wallet(user)
    syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)
    bal = _wallet_balances_dict(wallet, syp_curr, syp_buy_rate)

    kyc_req = KYCRequest.objects.filter(user=user).order_by("-created_at").first()
    kyc_status = kyc_req.status if kyc_req else ("approved" if getattr(user, "is_verified", False) else "none")
    orders_total = Order.all_objects.filter(customer=user).count()
    orders_completed = Order.all_objects.filter(customer=user, status=Order.Status.COMPLETED).count()

    resp = {
        "status": "success",
        "is_authenticated": True,
        "app_auth_token": _issue_app_auth_token(user),
        "message": "تم حفظ التعديلات بنجاح" if request.method == "POST" else "",
        "profile": {
            "uid": getattr(user, "uid", "") or str(user.public_uuid)[:8].upper(),
            "username": user.username,
            "email": user.email,
            "first_name": user.first_name or "",
            "last_name": user.last_name or "",
            "full_name": user.display_name,
            "phone": user.phone or "",
            "tier": getattr(user, "tier", "customer"),
            "tier_ar": user.get_tier_display() if hasattr(user, "get_tier_display") else "عميل",
            "email_verified": bool(user.email_verified),
            "kyc_status": kyc_status,
            "two_factor_enabled": bool(user.two_factor_enabled or user.totp_enabled),
            "is_admin": _is_app_admin(user, req_store),
            "orders_total": orders_total,
            "orders_completed": orders_completed,
            "joined_at": timezone.localtime(user.created_at).strftime("%Y-%m-%d") if getattr(user, "created_at", None) else "",
        },
    }
    resp.update(bal)
    return JsonResponse(resp)


@csrf_exempt
def api_app_change_password(request):
    """Changes user password natively after verifying current password."""
    if request.method != "POST":
        return JsonResponse({"status": "error", "message": "Method not allowed"}, status=405)

    from apps.site.views import _get_app_user, _issue_app_auth_token

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً."}, status=401)

    data = _parse_json_body(request)
    curr_pw = str(data.get("current_password") or "")
    new_pw = str(data.get("new_password") or "")
    confirm_pw = str(data.get("confirm_password") or new_pw)

    if not user.check_password(curr_pw):
        return JsonResponse({"status": "error", "message": "كلمة المرور الحالية غير صحيحة."}, status=400)
    if len(new_pw) < 8:
        return JsonResponse({"status": "error", "message": "كلمة المرور الجديدة يجب أن تتكون من 8 خانات على الأقل."}, status=400)
    if new_pw != confirm_pw:
        return JsonResponse({"status": "error", "message": "تأكيد كلمة المرور غير متطابق."}, status=400)

    user.set_password(new_pw)
    user.save(update_fields=["password"])
    return JsonResponse({
        "status": "success",
        "app_auth_token": _issue_app_auth_token(user),
        "message": "تم تحديث كلمة المرور بنجاح!",
    })


@csrf_exempt
def api_app_validate_coupon(request):
    """
    Validates a Coupon code against either a single variant or a multi-item Native Cart
    using Raqamiyat's authoritative server-side `validate_coupon` rules.
    """
    from apps.orders.services import calculate_variant_subtotal, validate_coupon
    from apps.site.views import _get_app_syp_currency_and_rates, _get_app_user

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"valid": False, "requires_auth": True, "message": "يرجى تسجيل الدخول أولاً لاستخدام كود الخصم."}, status=401)

    data = _parse_json_body(request) if request.method == "POST" else request.GET
    code = str(data.get("code") or "").strip()
    if not code:
        return JsonResponse({"valid": False, "message": "يرجى إدخال كود الخصم."}, status=400)

    req_store = getattr(request, "store", None)
    store_filter = {"store": req_store} if req_store else {"store__isnull": True}
    coupon = Coupon.all_objects.filter(code__iexact=code, is_active=True, **store_filter).first()
    if not coupon:
        return JsonResponse({"valid": False, "message": "كود الخصم غير صحيح أو غير فعال."}, status=400)

    _, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)

    cart_items = data.get("cart_items") if isinstance(data, dict) else None
    subtotal = Decimal("0.00")
    first_variant = None

    if isinstance(cart_items, list) and cart_items:
        for ci in cart_items:
            if not isinstance(ci, dict):
                continue
            vid = str(ci.get("variant_id") or "").strip()
            pid = str(ci.get("product_id") or "").strip()
            qty = max(1, int(ci.get("quantity") or 1))
            v = None
            if vid and vid != "default":
                v = ProductVariant.all_objects.select_related("product").filter(id=vid).first()
            if not v and pid:
                v = ProductVariant.all_objects.select_related("product").filter(product_id=pid, is_active=True).first()
            if v:
                if first_variant is None:
                    first_variant = v
                subtotal += calculate_variant_subtotal(v, user, qty)
    else:
        vid = str(data.get("variant_id") or "").strip()
        pid = str(data.get("product_id") or "").strip()
        qty = max(1, int(data.get("quantity") or 1))
        if vid and vid != "default":
            first_variant = ProductVariant.all_objects.select_related("product").filter(id=vid).first()
        if not first_variant and pid:
            first_variant = ProductVariant.all_objects.select_related("product").filter(product_id=pid, is_active=True).first()
        if first_variant:
            subtotal = calculate_variant_subtotal(first_variant, user, qty)

    if not first_variant or subtotal <= Decimal("0.00"):
        return JsonResponse({"valid": False, "message": "لا توجد منتجات صالحة لتطبيق الخصم."}, status=400)

    try:
        discount = validate_coupon(coupon, user, first_variant, subtotal=subtotal)
        final_total = max(Decimal("0.00"), subtotal - discount)
        return JsonResponse({
            "valid": True,
            "code": coupon.code,
            "subtotal_usd": float(subtotal),
            "discount_usd": float(discount),
            "discount_syp": round(float(discount) * syp_buy_rate, 0),
            "final_total_usd": float(final_total),
            "final_total_syp": round(float(final_total) * syp_buy_rate, 0),
            "message": f"تم تطبيق الكوبون ({coupon.code}): خصم ${float(discount):.2f}!",
        })
    except ValueError as exc:
        return JsonResponse({"valid": False, "message": str(exc)}, status=400)
    except Exception:
        return JsonResponse({"valid": False, "message": "تعذر التحقق من الكوبون حالياً."}, status=400)


def api_app_order_detail(request, pk):
    """
    Full Native Order Detail endpoint (items, pricing, coupon discount, fulfillment codes,
    customer inputs, status logs, cancel eligibility, and refund request eligibility).
    """
    from apps.site.templatetags.site_tags import clean_fulfillment_items
    from apps.site.views import _get_app_syp_currency_and_rates, _get_app_user, _resolve_abs_app_url

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "error", "requires_auth": True, "message": "غير مصرح"}, status=401)

    order = (
        Order.all_objects.filter(pk=pk, customer=user)
        .prefetch_related("items__variant__product", "logs")
        .first()
    )
    if not order:
        return JsonResponse({"status": "error", "message": "الطلب غير موجود."}, status=404)

    req_store = getattr(request, "store", None)
    syp_curr, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)

    items_out = []
    for it in order.items.all():
        v = it.variant
        p = v.product if v else None
        u_usd = float(it.unit_price or 0)
        items_out.append({
            "id": str(it.id),
            "product_id": str(p.id) if p else "",
            "product_name": p.name if p else (v.name if v else "منتج رقميات"),
            "variant_name": v.name if v else "",
            "image_url": _resolve_abs_app_url(request, p.image.url) if (p and p.image) else "",
            "quantity": it.quantity,
            "unit_price_usd": round(u_usd, 2),
            "subtotal_usd": round(u_usd * it.quantity, 2),
            "subtotal_syp": round(u_usd * it.quantity * syp_buy_rate, 0),
        })

    ff_dict = {}
    try:
        ff_dict = {str(k): str(v) for k, v in clean_fulfillment_items(order.fulfillment_data)}
    except Exception:
        pass

    logs_out = []
    try:
        for lg in order.logs.all().order_by("-created_at")[:15]:
            logs_out.append({
                "status": lg.status,
                "note": lg.note or "",
                "created_at": timezone.localtime(lg.created_at).strftime("%Y-%m-%d %H:%M") if lg.created_at else "",
            })
    except Exception:
        pass

    meta = order.metadata if isinstance(order.metadata, dict) else {}
    pay_prov = (meta.get("payment_provider") or meta.get("payment_gateway") or "wallet").lower()
    pay_label_map = {
        "wallet": "محفظة رقميات",
        "sham_cash": "شام كاش (ShamCash)",
        "shamcash": "شام كاش (ShamCash)",
        "mtn_pay": "كاش موبايل (MTN)",
        "syriatel_cash": "سيريتل كاش (Syriatel Cash)",
        "paymera": "بيميرا (Paymera)",
    }

    total_usd = float(order.total_amount or 0)
    subtotal_usd = float(order.subtotal or total_usd)
    discount_usd = max(0.0, subtotal_usd - total_usd)
    total_syp = round(total_usd * syp_buy_rate, 0)
    if syp_curr:
        try:
            total_syp = float(syp_curr.from_base(Decimal(str(total_usd)), "deposit"))
        except Exception:
            pass

    ship_fee_usd = float(meta.get("shipping_fee_usd") or 0.0)
    ship_fee_syp = round(ship_fee_usd * syp_buy_rate, 0)
    ship_map_url = str(meta.get("shipping_map_url") or "").strip()
    if not ship_map_url and meta.get("shipping_lat") and meta.get("shipping_lng"):
        ship_map_url = f"https://www.google.com/maps?q={meta.get('shipping_lat')},{meta.get('shipping_lng')}"

    return JsonResponse({
        "status": "success",
        "order": {
            "id": str(order.id),
            "number": str(order.number),
            "status": order.status,
            "status_ar": order.get_status_display(),
            "is_paid": bool(order.is_paid),
            "has_physical_products": bool(getattr(order, "has_physical_products", False)),
            "payment_method_ar": pay_label_map.get(pay_prov, pay_prov),
            "subtotal_usd": round(subtotal_usd, 2),
            "discount_usd": round(discount_usd, 2),
            "total_usd": round(total_usd, 2),
            "total_syp": round(total_syp, 0),
            "shipping_info": {
                "name": order.shipping_name or "",
                "delegate_name": str(meta.get("shipping_delegate_name") or ""),
                "phone": order.shipping_phone or "",
                "alt_phone": str(meta.get("shipping_alt_phone") or ""),
                "address": order.shipping_address or "",
                "governorate": str(meta.get("shipping_governorate") or ""),
                "area": str(meta.get("shipping_area") or ""),
                "street": str(meta.get("shipping_street") or ""),
                "building": str(meta.get("shipping_building") or ""),
                "floor": str(meta.get("shipping_floor") or ""),
                "notes": str(meta.get("shipping_notes") or ""),
                "eta": str(meta.get("shipping_eta") or ""),
                "fee_usd": round(ship_fee_usd, 2),
                "fee_syp": ship_fee_syp,
                "is_free": bool(meta.get("shipping_is_free", ship_fee_usd == 0.0)),
                "google_maps_url": ship_map_url,
            },
            "created_at": timezone.localtime(order.created_at).strftime("%Y-%m-%d %H:%M") if order.created_at else "",
            "items": items_out,
            "fulfillment": ff_dict,
            "customer_inputs": order.formatted_metadata() if hasattr(order, "formatted_metadata") else [],
            "logs": logs_out,
            "can_cancel": bool(order.status == Order.Status.PENDING and not order.is_paid),
            "refund_requested": bool(meta.get("refund_requested", False)),
            "can_request_refund": bool(
                order.is_paid
                and order.status not in (Order.Status.CANCELLED, Order.Status.REFUNDED)
                and not meta.get("refund_requested", False)
            ),
        },
    })


@csrf_exempt
def api_app_notifications_mark_read(request):
    """Marks personal notifications as read from the Native Android App."""
    from apps.site.views import _get_app_user

    user = _get_app_user(request)
    if not user or not user.is_authenticated:
        return JsonResponse({"status": "ok"})

    Notification.objects.filter(user=user, is_read=False).update(is_read=True)
    return JsonResponse({"status": "success", "message": "تم تعليم جميع الإشعارات كمقروءة."})


def _extract_legal_text_from_template(template_rel_path: str) -> str:
    """
    Reads the exact website legal HTML template and extracts its clean, structured
    Arabic text character-for-character so the Android app is always 100% synced
    with the website's legal pages.
    """
    import os
    import re
    from html.parser import HTMLParser
    from django.conf import settings

    full_path = os.path.join(settings.BASE_DIR, "apps", "site", "templates", *template_rel_path.split("/"))
    if not os.path.exists(full_path):
        return ""

    raw = open(full_path, "r", encoding="utf-8").read()
    # Extract only {% block content %} ... {% endblock %}
    m = re.search(r"\{%\s*block\s+content\s*%\}(.*?)\{%\s*endblock\s*%\}", raw, flags=re.S)
    body = m.group(1) if m else raw
    # Strip any remaining Django tags/variables cleanly
    body = re.sub(r"\{%.*?%\}", "", body, flags=re.S)
    body = re.sub(r"\{\{.*?\}\}", "", body, flags=re.S)

    class _LegalTextParser(HTMLParser):
        def __init__(self):
            super().__init__()
            self.parts = []
            self.skip = False
            self.in_li = False

        def handle_starttag(self, tag, attrs):
            t = tag.lower()
            if t in ("script", "style"):
                self.skip = True
            elif t in ("h1", "h2", "h3"):
                self.parts.append("\n\n")
            elif t == "p":
                self.parts.append("\n\n")
            elif t == "li":
                self.in_li = True
                self.parts.append("\n• ")
            elif t == "br":
                self.parts.append("\n")

        def handle_endtag(self, tag):
            t = tag.lower()
            if t in ("script", "style"):
                self.skip = False
            elif t == "li":
                self.in_li = False

        def handle_data(self, data):
            if self.skip:
                return
            txt = re.sub(r"\s+", " ", data)
            if txt.strip():
                self.parts.append(txt)

    parser = _LegalTextParser()
    parser.feed(body)
    joined = "".join(parser.parts)
    # Clean spacing around newlines while keeping exact Arabic wording intact
    lines = [re.sub(r"\s+", " ", ln).strip() for ln in joined.splitlines()]
    out = []
    for ln in lines:
        if not ln:
            if out and out[-1] != "":
                out.append("")
        else:
            out.append(ln)
    return "\n".join(out).strip()


def _build_social_links_payload():
    links = []
    try:
        for s in SocialMediaLink.objects.filter(is_active=True).order_by("display_order", "name"):
            links.append({
                "id": str(s.id),
                "name": s.name,
                "url": s.url,
                "icon_class": s.icon_class or "",
            })
    except Exception:
        pass
    return links


def _build_platform_reviews_payload(limit=12):
    out = []
    try:
        qs = Testimonial.objects.filter(is_approved=True).select_related("user").order_by("-created_at")[:limit]
        for t in qs:
            author = "عميل رقميات"
            if getattr(t, "display_name_publicly", True) and getattr(t, "user", None):
                author = (t.user.display_name or t.user.get_full_name() or "عميل رقميات").strip()
            out.append({
                "id": str(t.id),
                "author_name": author,
                "rating": int(getattr(t, "rating", 5) or 5),
                "text": t.text or "",
                "admin_reply": t.admin_reply or "",
                "created_at": timezone.localtime(t.created_at).strftime("%Y-%m-%d") if t.created_at else "",
            })
    except Exception:
        pass
    return out


def _build_legal_meta_dict(social_links=None, store=None):
    from apps.common.legal_defaults import LEGAL_DEFAULTS
    try:
        from apps.common.models import LegalPolicyConfig
        cfg = LegalPolicyConfig.get_settings(store=store)
    except Exception:
        cfg = None

    def _v(key):
        return (getattr(cfg, key, "") or "").strip() if cfg else LEGAL_DEFAULTS.get(key, "")

    cr_num = _v("cr_number") or "98580"
    return {
        "store_name": _v("store_name") or "منصة رقميات | RAQAMIYAT",
        "legal_entity": _v("legal_entity") or "مؤسسة رامي قصاص بن ماهر",
        "cr_number": cr_num,
        "cr_city": f"س.ت حلب {cr_num}",
        "center_address": _v("center_address") or "حلب — الأنصاري الشرقي — جانب حلويات الأفراح",
        "mailing_address": _v("mailing_address") or "حلب — الفرقان — مكتب المرن رقم 20 ضمن منطقة A",
        "map_url": _v("map_url") or "https://maps.app.goo.gl/DhoKs6niQfkYPmKb9",
        "official_url": "https://raqamiyatapp.com",
        "support_email": _v("support_email") or "raqamiyatapp@gmail.com",
        "social_links": social_links if social_links is not None else _build_social_links_payload(),
    }


def api_app_legal_pages(request):
    """
    Returns official Arabic legal policies & corporate registry details of Raqamiyat
    synced directly from LegalPolicyConfig (Control Panel CMS -> Website -> Android App).
    """
    from apps.common.legal_defaults import LEGAL_DEFAULTS
    from apps.common.models import LegalPolicyConfig

    store = getattr(request, "store", None)
    cfg = LegalPolicyConfig.get_settings(store=store)
    meta = _build_legal_meta_dict(store=store)

    def _doc_text(prefix):
        title = (getattr(cfg, f"{prefix}_title", "") or LEGAL_DEFAULTS.get(f"{prefix}_title", "")).strip()
        sub = (getattr(cfg, f"{prefix}_subtitle", "") or LEGAL_DEFAULTS.get(f"{prefix}_subtitle", "")).strip()
        body = (getattr(cfg, f"{prefix}_body", "") or LEGAL_DEFAULTS.get(f"{prefix}_body", "")).strip()
        parts = [p for p in (title, sub, body) if p]
        return "\n\n".join(parts)

    return JsonResponse({
        "status": "success",
        **meta,
        "about_us": _doc_text("about_us"),
        "privacy_policy": _doc_text("privacy_policy"),
        "terms_of_service": _doc_text("terms_of_service"),
        "delivery_policy": _doc_text("delivery_policy"),
        "refund_policy": _doc_text("refund_policy"),
    })


@csrf_exempt
def api_app_support_chat(request):
    """
    Native Live Support Chat API connected directly to the website's `apps.support`
    ChatRoom & ChatMessage models so app messages appear live for support staff.
    """
    from apps.site.views import _get_app_user
    from apps.support.models import ChatMessage, ChatRoom, SupportSettings

    active_store = getattr(request, "store", None)
    user = _get_app_user(request)
    is_auth = bool(user and user.is_authenticated)

    if not is_auth:
        if request.method == "POST":
            return JsonResponse({
                "status": "error",
                "requires_auth": True,
                "message": "يرجى تسجيل الدخول أولاً لبدء الدردشة المباشرة مع فريق الدعم.",
            }, status=401)
        settings_obj = SupportSettings.objects.first()
        welcome_text = (
            settings_obj.welcome_message
            if settings_obj and getattr(settings_obj, "welcome_message", "")
            else "مرحباً بك في دعم رقميات! سجّل دخولك لبدء المحادثة المباشرة مع فريقنا."
        )
        return JsonResponse({
            "status": "ok",
            "requires_auth": True,
            "room_id": "",
            "messages": [{
                "id": "welcome",
                "text": welcome_text,
                "is_staff": True,
                "sender_name": "دعم رقميات",
                "created_at": "",
            }],
        })

    room = (
        ChatRoom.objects.filter(store=active_store, user=user)
        .exclude(status=ChatRoom.Status.CLOSED)
        .order_by("-updated_at")
        .first()
    )
    if not room:
        room = ChatRoom.objects.create(
            store=active_store,
            user=user,
            subject="دردشة مباشرة من تطبيق رقميات",
        )
        settings_obj = SupportSettings.objects.first()
        welcome_text = (
            settings_obj.welcome_message
            if settings_obj and getattr(settings_obj, "welcome_message", "")
            else "مرحباً بك في دعم رقميات! كيف يمكننا مساعدتك اليوم؟"
        )
        UserModel = get_user_model()
        staff_sender = UserModel.objects.filter(is_superuser=True).first() or UserModel.objects.filter(is_staff=True).first()
        if staff_sender:
            ChatMessage.objects.create(
                room=room,
                sender=staff_sender,
                text=welcome_text,
                is_staff_reply=True,
            )

    if request.method == "POST":
        data = _parse_json_body(request)
        text = str(data.get("text") or data.get("message") or "").strip()
        if not text:
            return JsonResponse({"status": "error", "message": "يرجى كتابة رسالتك أولاً."}, status=400)
        if len(text) > 2000:
            text = text[:2000]
        ChatMessage.objects.create(
            room=room,
            sender=user,
            text=text,
            is_staff_reply=False,
        )
        room.unread_staff_count = (room.unread_staff_count or 0) + 1
        room.save(update_fields=["unread_staff_count", "updated_at"])
        try:
            from apps.notifications.services import notify_staff
            notify_staff(
                title=f"رسالة دعم جديدة من {user.display_name or user.email}",
                body=text[:140],
                action_url=f"/support/chats/{room.id}/",
                store=active_store,
            )
        except Exception:
            pass
    else:
        if room.unread_user_count:
            room.unread_user_count = 0
            room.save(update_fields=["unread_user_count"])

    msgs = []
    for m in room.messages.select_related("sender").order_by("created_at")[:100]:
        sender_name = "فريق دعم رقميات" if m.is_staff_reply else (user.display_name or user.username or "أنت")
        msgs.append({
            "id": str(m.id),
            "text": m.text or "",
            "is_staff": bool(m.is_staff_reply),
            "sender_name": sender_name,
            "created_at": timezone.localtime(m.created_at).strftime("%H:%M") if m.created_at else "",
        })

    return JsonResponse({
        "status": "success",
        "room_id": str(room.id),
        "room_status": room.status,
        "messages": msgs,
    })


def api_site_search_suggest(request):
    """
    Fast read-only JSON autocomplete endpoint for the storefront live search bar.
    Returns up to 8 matching active products with thumbnail, category, price, and URL.
    """
    from django.db.models import Q
    from apps.site.views import _get_app_syp_currency_and_rates, _resolve_abs_app_url

    q = (request.GET.get("q") or "").strip()
    if len(q) < 2:
        return JsonResponse({"results": []})

    req_store = getattr(request, "store", None)
    store_filter = {"store": req_store} if req_store else {"store__isnull": True}
    qs = (
        Product.all_objects.filter(is_active=True, **store_filter)
        .filter(
            Q(name__icontains=q)
            | Q(description__icontains=q)
            | Q(category__name__icontains=q)
            | Q(variants__sku__icontains=q)
        )
        .select_related("category")
        .prefetch_related("variants")
        .distinct()[:8]
    )

    cur_code = (request.session.get("currency") or "USD").upper()
    _, syp_buy_rate, _ = _get_app_syp_currency_and_rates(req_store)

    results = []
    for p in qs:
        variants = [v for v in p.variants.all() if getattr(v, "is_active", True)]
        v0 = variants[0] if variants else None
        usd_val = float(getattr(v0, "price", None) or getattr(p, "price", 0) or 0)
        if cur_code == "SYP":
            price_disp = f"{int(round(usd_val * syp_buy_rate)):,} ل.س"
        else:
            price_disp = f"${usd_val:,.2f}"
        img_url = _resolve_abs_app_url(request, p.image.url) if getattr(p, "image", None) else ""
        results.append({
            "id": str(p.id),
            "name": p.name,
            "category": p.category.name if p.category else "متجر رقميات",
            "image": img_url,
            "price_display": price_disp,
            "is_out_of_stock": bool(getattr(p, "is_out_of_stock", False)),
            "url": reverse("product_detail", args=[p.id]),
        })

    return JsonResponse({"results": results})


@csrf_exempt
def api_app_product_reviews(request, pk):
    """
    GET: Approved 5-star reviews for a product + current buyer's eligibility (`can_review`) & existing review.
    POST: Verified buyers submit/update a 1-5 star rating & written review (enters pending admin queue).
    """
    from django.shortcuts import get_object_or_404
    from apps.site.views import _clear_reviews_showcase_caches, _get_app_user, _user_eligible_product_order

    product = get_object_or_404(Product.all_objects, pk=pk, is_active=True)
    user = _get_app_user(request)
    is_auth = bool(user and user.is_authenticated)

    if request.method == "POST":
        if not is_auth:
            return JsonResponse({"status": "error", "message": "يرجى تسجيل الدخول أولاً لإضافة تقييم."}, status=401)
        qualifying_order = _user_eligible_product_order(user, product)
        if not qualifying_order:
            return JsonResponse(
                {"status": "error", "message": "يمكن فقط لمن اشترى هذا المنتج وتأكد طلبه إضافة تقييم."},
                status=403,
            )
        data = _parse_json_body(request)
        try:
            rating_val = int(data.get("rating", 0))
        except (TypeError, ValueError):
            rating_val = 0
        comment_val = (data.get("comment") or "").strip()
        if rating_val < 1 or rating_val > 5:
            return JsonResponse({"status": "error", "message": "اختر تقييماً بين 1 و5 نجوم."}, status=400)
        if len(comment_val) < 5:
            return JsonResponse({"status": "error", "message": "يرجى كتابة وصف مختصر لتجربتك (5 أحرف على الأقل)."}, status=400)

        rev, _ = ProductReview.objects.update_or_create(
            product=product,
            user=user,
            defaults={
                "order": qualifying_order,
                "rating": rating_val,
                "comment": comment_val[:1200],
                "status": ProductReview.Status.PENDING,
                "reviewed_at": None,
                "reviewed_by": None,
            },
        )
        _clear_reviews_showcase_caches()
        return JsonResponse({
            "status": "success",
            "message": "شكراً لتقييمك! تم استلام تقييمك وسينشر بعد موافقة الإدارة.",
            "review": {
                "id": str(rev.id),
                "rating": rev.rating,
                "comment": rev.comment,
                "moderation_status": rev.status,
            },
        })

    approved_qs = list(
        ProductReview.objects.filter(product=product, status=ProductReview.Status.APPROVED)
        .select_related("user")
        .order_by("-created_at")[:30]
    )
    reviews_out = []
    for r in approved_qs:
        author = (r.user.display_name or r.user.get_full_name() or "عميل رقميات").strip() if r.user else "عميل رقميات"
        reviews_out.append({
            "id": str(r.id),
            "author_name": author,
            "rating": int(r.rating),
            "comment": r.comment or "",
            "admin_note": r.admin_note or "",
            "created_at": timezone.localtime(r.created_at).strftime("%Y-%m-%d") if r.created_at else "",
        })

    reviews_count = len(reviews_out)
    avg_rating = round(sum(x["rating"] for x in reviews_out) / reviews_count, 1) if reviews_count else 0.0
    can_review = bool(_user_eligible_product_order(user, product)) if is_auth else False
    user_rev_obj = ProductReview.objects.filter(product=product, user=user).first() if is_auth else None

    return JsonResponse({
        "status": "success",
        "avg_rating": avg_rating,
        "reviews_count": reviews_count,
        "can_review": can_review,
        "user_review": {
            "id": str(user_rev_obj.id),
            "rating": int(user_rev_obj.rating),
            "comment": user_rev_obj.comment,
            "moderation_status": user_rev_obj.status,
        } if user_rev_obj else None,
        "reviews": reviews_out,
    })


@csrf_exempt
def api_app_testimonials(request):
    """
    GET: Approved RAQAMIYAT platform reviews displayed on Homepage.
    POST: Authenticated users submit a 1-5 star review of platform RAQAMIYAT (enters pending moderation).
    """
    from apps.site.views import _clear_reviews_showcase_caches, _get_app_user

    if request.method == "POST":
        user = _get_app_user(request)
        if not user or not user.is_authenticated:
            return JsonResponse({"status": "error", "message": "يرجى تسجيل الدخول لإرسال تقييمك للمنصة."}, status=401)
        data = _parse_json_body(request)
        try:
            rating_val = int(data.get("rating", 5))
        except (TypeError, ValueError):
            rating_val = 5
        text_val = (data.get("text") or data.get("comment") or "").strip()
        public_name = bool(data.get("display_name_publicly", True))
        if rating_val < 1 or rating_val > 5:
            return JsonResponse({"status": "error", "message": "يرجى اختيار تقييم من 1 إلى 5 نجوم."}, status=400)
        if len(text_val) < 5:
            return JsonResponse({"status": "error", "message": "يرجى كتابة رأيك وتجربتك مع المنصة (5 أحرف على الأقل)."}, status=400)

        t = Testimonial.objects.create(
            user=user,
            text=text_val[:1200],
            rating=rating_val,
            display_name_publicly=public_name,
            is_approved=False,
            moderation_status=Testimonial.ModerationStatus.PENDING,
        )
        _clear_reviews_showcase_caches()
        return JsonResponse({
            "status": "success",
            "message": "شكراً لتقييمك منصة رقميات! سيتم نشر تقييمك بعد مراجعة الإدارة.",
            "id": str(t.id),
        })

    return JsonResponse({
        "status": "success",
        "reviews": _build_platform_reviews_payload(limit=24),
    })
