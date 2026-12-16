"""
Central Syrian Governorates & Neighborhoods Catalog + Server-Side Shipping Rate Helpers.
Aleppo enjoys Same-Day Free Delivery ($0.00); all other governorates use Admin-configured fees.
"""
from decimal import Decimal

SYRIAN_GOVERNORATES = [
    {
        "code": "aleppo",
        "name": "حلب",
        "default_fee_usd": 0.0,
        "default_is_free": True,
        "default_eta": "توصيل مجاني بنفس اليوم في حلب",
        "areas": [
            "الفرقان", "الموكامبو", "الشهباء", "حلب الجديدة", "السريان الجديدة",
            "السريان القديمة", "الأعظمية", "الحمدانية", "سيف الدولة", "صلاح الدين",
            "الجميلية", "العزيزية", "السبيل", "الأشرفية", "الميدان", "السليمانية",
            "باب الفرج", "الصاخور", "هنانو", "باب النيرب", "الشيخ مقصود", "اعزاز",
            "عفرين", "منبج", "الباب"
        ],
    },
    {
        "code": "damascus",
        "name": "دمشق",
        "default_fee_usd": 4.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "المزة", "أبو رمانة", "المالكي", "الشعلان", "كفرسوسة", "الميدان",
            "البرامكة", "القصاع", "باب توما", "ركن الدين", "المهاجرين", "مشروع دمر",
            "برزة", "الزاهرة", "القابون", "باب مصلى", "التجارة"
        ],
    },
    {
        "code": "rural_damascus",
        "name": "ريف دمشق",
        "default_fee_usd": 5.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "جرمانا", "صحنايا", "أشرفية صحنايا", "قدسيا", "التل", "دوما",
            "داريا", "معضمية الشام", "قطنا", "الكسوة", "يبرود", "النبك", "الزبداني"
        ],
    },
    {
        "code": "homs",
        "name": "حمص",
        "default_fee_usd": 4.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "الوعر", "الغوطة", "الإنشاءات", "عكرمة", "الزهراء", "الحمرا",
            "المحطة", "الدبلان", "باب السباع", "الخالدية", "تدمر", "القصير", "تلكلخ"
        ],
    },
    {
        "code": "hama",
        "name": "حماة",
        "default_fee_usd": 4.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "القصور", "الشريعة", "المرابط", "جنوب الملعب", "الحاضر",
            "حي البعث", "الصابونية", "مصياف", "السلمية", "محردة", "السقيلبية"
        ],
    },
    {
        "code": "latakia",
        "name": "اللاذقية",
        "default_fee_usd": 4.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "الزراعة", "المشروع السابع", "المشروع العاشر", "الصليبة", "الرمل الشمالي",
            "الأوقاف", "ضاحية تشرين", "الكورنيش الغربي", "جبلة", "القرداحة", "الحفة"
        ],
    },
    {
        "code": "tartus",
        "name": "طرطوس",
        "default_fee_usd": 4.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "الكورنيش", "الميناء", "الحمرات", "حي الإنشاءات", "المشبكة",
            "بانياس", "صافيتا", "الدريكيش", "الشيخ بدر"
        ],
    },
    {
        "code": "idlib",
        "name": "إدلب",
        "default_fee_usd": 3.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 ساعة",
        "areas": [
            "وسط المدينة", "القصور", "الدانا", "سرمدا", "أريحا",
            "معرة النعمان", "جسر الشغور", "سراقب", "حارم"
        ],
    },
    {
        "code": "deir_ez_zor",
        "name": "دير الزور",
        "default_fee_usd": 6.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "القصور", "الجورة", "الموظفين", "الوادي", "البوكمال", "الميادين"
        ],
    },
    {
        "code": "raqqa",
        "name": "الرقة",
        "default_fee_usd": 5.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "وسط المدينة", "المشلب", "الرميلة", "السباهية", "الطبقة"
        ],
    },
    {
        "code": "hasakah",
        "name": "الحسكة",
        "default_fee_usd": 6.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "العزيزية", "الصالحية", "غويران", "النشوة", "القامشلي", "رأس العين", "المالكية"
        ],
    },
    {
        "code": "daraa",
        "name": "درعا",
        "default_fee_usd": 5.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "المحطة", "السحاري", "السبيل", "درعا البلد", "إزرع", "نوى", "الصنمين"
        ],
    },
    {
        "code": "sweida",
        "name": "السويداء",
        "default_fee_usd": 5.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "وسط المدينة", "طريق قنوات", "الشعلة", "شهبا", "صلخد", "القريا"
        ],
    },
    {
        "code": "quneitra",
        "name": "القنيطرة",
        "default_fee_usd": 6.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "خان أرنبة", "مدينة البعث", "جبا", "حضر"
        ],
    },
]

_GOV_BY_CODE = {g["code"]: g for g in SYRIAN_GOVERNORATES}
_GOV_BY_NAME = {g["name"]: g for g in SYRIAN_GOVERNORATES}


def build_shipping_rates_list(saved_overrides=None, syp_rate=15000.0):
    """Returns full ordered list of Syrian governorates merged with Admin overrides."""
    overrides = saved_overrides if isinstance(saved_overrides, dict) else {}
    rate_val = float(syp_rate or 15000.0)
    out = []
    for g in SYRIAN_GOVERNORATES:
        code = g["code"]
        ov = overrides.get(code) or overrides.get(g["name"]) or {}
        if not isinstance(ov, dict):
            ov = {}
        enabled = bool(ov.get("enabled", True))
        is_free = bool(ov.get("is_free", g["default_is_free"]))
        try:
            fee_usd = float(ov.get("fee_usd", g["default_fee_usd"]))
        except (TypeError, ValueError):
            fee_usd = float(g["default_fee_usd"])
        if is_free or fee_usd < 0:
            fee_usd = 0.0
        eta = str(ov.get("eta") or g["default_eta"]).strip() or g["default_eta"]
        out.append({
            "code": code,
            "name": g["name"],
            "fee_usd": round(fee_usd, 2),
            "fee_syp": round(fee_usd * rate_val, 0),
            "is_free": is_free or fee_usd == 0.0,
            "is_aleppo": code == "aleppo",
            "same_day": code == "aleppo",
            "eta": eta,
            "enabled": enabled,
            "areas": list(g["areas"]),
        })
    return out


def compute_governorate_shipping_fee(governorate_raw, saved_overrides=None):
    """Server-authoritative shipping fee calculator for any Syrian governorate code/name."""
    raw = str(governorate_raw or "").strip()
    if not raw:
        return Decimal("0.00"), "", False, ""
    g = _GOV_BY_CODE.get(raw.lower()) or _GOV_BY_NAME.get(raw)
    if not g:
        # Try substring match
        for item in SYRIAN_GOVERNORATES:
            if item["name"] in raw or raw.lower() == item["code"]:
                g = item
                break
    if not g:
        return Decimal("0.00"), raw, False, ""

    overrides = saved_overrides if isinstance(saved_overrides, dict) else {}
    ov = overrides.get(g["code"]) or overrides.get(g["name"]) or {}
    if not isinstance(ov, dict):
        ov = {}
    if ov.get("enabled") is False:
        raise ValueError(f"خدمة الشحن غير متوفرة حالياً إلى محافظة {g['name']}.")

    is_free = bool(ov.get("is_free", g["default_is_free"]))
    try:
        fee_usd = Decimal(str(ov.get("fee_usd", g["default_fee_usd"])))
    except Exception:
        fee_usd = Decimal(str(g["default_fee_usd"]))
    if is_free or fee_usd <= Decimal("0.00"):
        fee_usd = Decimal("0.00")
        is_free = True
    eta = str(ov.get("eta") or g["default_eta"]).strip()
    return fee_usd.quantize(Decimal("0.01")), g["name"], is_free, eta
