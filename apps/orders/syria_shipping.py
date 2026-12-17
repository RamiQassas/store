"""
Central Syrian Governorates & Neighborhoods Catalog + Server-Side Shipping Rate Helpers.
Aleppo enjoys Same-Day Free Delivery ($0.00); all other governorates use Admin-configured fees & areas.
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
            "الفرقان", "الموكامبو", "الشهباء", "الشهباء الجديدة", "الشهباء القديمة",
            "حلب الجديدة", "حلب الجديدة شمالي", "حلب الجديدة جنوبي", "الميريديان",
            "السريان الجديدة", "السريان القديمة", "الأعظمية", "الحمدانية",
            "سيف الدولة", "صلاح الدين", "الجميلية", "العزيزية", "السبيل",
            "الأشرفية", "الميدان", "السليمانية", "المحافظة", "الفيلات",
            "جمعية الزهراء", "شارع النيل", "تشرين", "الخالدية", "مارتيني",
            "الأنصاري الشرقي", "الأنصاري الغربي", "الإذاعة", "بستان القصر",
            "الكلاسة", "السكري", "المشهد", "الراموسة", "الشيخ سعيد",
            "الشعار", "مساكن هنانو", "هنانو", "الصاخور", "قاضي عسكر",
            "باب الفرج", "باب النيرب", "باب الحديد", "الجبيلة", "الشيخ مقصود",
            "الليرمون", "خان العسل", "السفيرة", "الأتارب", "دارة عزة",
            "اعزاز", "عفرين", "منبج", "الباب", "تادف", "جرابلس"
        ],
    },
    {
        "code": "damascus",
        "name": "دمشق",
        "default_fee_usd": 4.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "المزة", "المزة فيلات غربية", "المزة فيلات شرقية", "المزة 86",
            "أبو رمانة", "المالكي", "الشعلان", "ساحة المحافظة", "الصالحية",
            "ساروجة", "كفرسوسة", "تنظيم كفرسوسة", "الميدان", "الزاهرة الجديدة",
            "الزاهرة القديمة", "البرامكة", "الحلبوني", "القصاع", "باب توما",
            "باب شرقي", "العباسيين", "التجارة", "العدوي", "المزرعة",
            "ركن الدين", "المهاجرين", "مشروع دمر", "دمر البلد", "برزة",
            "مساكن برزة", "القابون", "باب مصلى", "الدويلعة", "الطبالة",
            "القدم", "نهر عيشة", "مخيم اليرموك", "الحميدية", "الحريقة"
        ],
    },
    {
        "code": "rural_damascus",
        "name": "ريف دمشق",
        "default_fee_usd": 5.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "جرمانا", "صحنايا", "أشرفية صحنايا", "قدسيا", "ضاحية قدسيا",
            "الهامة", "جديدة عرطوز", "معضمية الشام", "داريا", "التل",
            "معربا", "صيدنايا", "التل الكبير", "دوما", "حرستا", "عربين",
            "سقبا", "كفربطنا", "المليحة", "ببيلا", "يلدا", "السيدة زينب",
            "الكسوة", "قطنا", "خان الشيح", "يبرود", "النبك", "قارة",
            "دير عطية", "القطيفة", "الضمير", "الزبداني", "مضايا", "بلودان"
        ],
    },
    {
        "code": "homs",
        "name": "حمص",
        "default_fee_usd": 4.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "الوعر", "الوعر الجديد", "الغوطة", "الإنشاءات", "عكرمة",
            "الزهراء", "الحمرا", "المحطة", "الدبلان", "باب السباع",
            "الخالدية", "جورة الشياح", "القرابيص", "باب تدمر", "دير بعلبة",
            "الأرمن", "النزهة", "وادي الذهب", "المهاجرين", "كرم الزيتون",
            "كرم الشامي", "المشرفة", "تدمر", "القصير", "تلكلخ", "الرستن", "تلبيسة"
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
            "حي البعث", "الصابونية", "المدينة", "البياض", "الطريق الحلبي",
            "كازو", "الفيحاء", "الشهباء", "جنوب الثكنة", "ضاحية أبي الفداء",
            "مصياف", "السلمية", "محردة", "السقيلبية", "طيبة الإمام", "صوران", "حلفايا"
        ],
    },
    {
        "code": "latakia",
        "name": "اللاذقية",
        "default_fee_usd": 4.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "الزراعة", "المشروع السابع", "المشروع العاشر", "مشروع صليبة",
            "الصليبة", "الأوقاف", "ضاحية تشرين", "الرمل الشمالي", "الرمل الجنوبي",
            "الكورنيش الغربي", "الكورنيش الجنوبي", "الأميركان", "الشاطئ الأزرق",
            "مشروع الأوقاف", "سقوبين", "مار تقلا", "طابيات", "الدعتور",
            "جبلة", "القرداحة", "الحفة", "كسب", "صلنفة"
        ],
    },
    {
        "code": "tartus",
        "name": "طرطوس",
        "default_fee_usd": 4.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 - 48 ساعة",
        "areas": [
            "الكورنيش البحري", "الميناء", "الحمرات", "الإنشاءات", "المشبكة",
            "الغدير", "الثورة", "الرادار", "الرمل", "العمارية", "ضاحية المجد",
            "بانياس", "صافيتا", "الدريكيش", "الشيخ بدر", "مشتى الحلو", "القدموس"
        ],
    },
    {
        "code": "idlib",
        "name": "إدلب",
        "default_fee_usd": 3.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 24 ساعة",
        "areas": [
            "وسط المدينة", "القصور", "الضبيط", "الجامعة", "الشمالي",
            "الصناعة", "الثورة", "الدانا", "سرمدا", "أطمة", "سرمين",
            "بنش", "تفتناز", "معرتمصرين", "أريحا", "سراقب", "معرة النعمان",
            "جسر الشغور", "حارم", "سلقين", "كفرنبل", "خان شيخون"
        ],
    },
    {
        "code": "deir_ez_zor",
        "name": "دير الزور",
        "default_fee_usd": 6.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "القصور", "الجورة", "الموظفين", "الوادي", "هرابش",
            "الطابية", "الحميدية", "الشيخ ياسين", "العرفي", "الميادين",
            "البوكمال", "العشارة", "موحسن", "القورية", "التبني"
        ],
    },
    {
        "code": "raqqa",
        "name": "الرقة",
        "default_fee_usd": 5.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "وسط المدينة", "المشلب", "الرميلة", "السباهية", "الثكنة",
            "الفردوس", "الدرعية", "سيف الدولة", "الطبقة", "المنصورة",
            "معدان", "تل أبيض", "سلوك", "الكرامة"
        ],
    },
    {
        "code": "hasakah",
        "name": "الحسكة",
        "default_fee_usd": 6.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "العزيزية", "الصالحية", "غويران", "النشوة", "المفتي",
            "المشيرفة", "تل حجر", "الناصرية", "القامشلي", "عامودا",
            "الدرباسية", "رأس العين", "المالكية", "تل تمر", "الشدادي", "اليعربية"
        ],
    },
    {
        "code": "daraa",
        "name": "درعا",
        "default_fee_usd": 5.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "المحطة", "السحاري", "السبيل", "المطار", "الكاشف",
            "شمال الخط", "درعا البلد", "طفس", "المزيريب", "إزرع",
            "نوى", "الصنمين", "بصرى الشام", "جاسم", "الحراك", "الشيخ مسكين"
        ],
    },
    {
        "code": "sweida",
        "name": "السويداء",
        "default_fee_usd": 5.5,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "وسط المدينة", "طريق قنوات", "الشعلة", "المشنف", "تشرين",
            "النهضة", "دوار المشنقة", "قنوات", "شهبا", "صلخد",
            "القريا", "عتيل", "الكفر", "عريقة", "شقا"
        ],
    },
    {
        "code": "quneitra",
        "name": "القنيطرة",
        "default_fee_usd": 6.0,
        "default_is_free": False,
        "default_eta": "التوصيل خلال 48 - 72 ساعة",
        "areas": [
            "خان أرنبة", "مدينة البعث", "جبا", "حضر", "نبع الصخر",
            "الحميدية", "الصمدانية", "مسحرة", "جباتا الخشب"
        ],
    },
]

_GOV_BY_CODE = {g["code"]: g for g in SYRIAN_GOVERNORATES}
_GOV_BY_NAME = {g["name"]: g for g in SYRIAN_GOVERNORATES}


def _clean_areas_list(raw_areas):
    out = []
    seen = set()
    for a in (raw_areas or []):
        name = str(a or "").strip()
        if name and name not in seen:
            seen.add(name)
            out.append(name)
    return out


def build_shipping_rates_list(saved_overrides=None, syp_rate=15000.0):
    """Returns full ordered list of Syrian governorates merged with Admin fee & hierarchical per-area pricing overrides."""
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
        gov_fee_rounded = round(fee_usd, 2)
        eta = str(ov.get("eta") or g["default_eta"]).strip() or g["default_eta"]

        if isinstance(ov.get("areas"), list):
            areas_out = _clean_areas_list(ov.get("areas"))
        else:
            areas_out = list(g["areas"])

        raw_area_fees = ov.get("area_fees") if isinstance(ov.get("area_fees"), dict) else {}
        area_details = []
        for area_name in areas_out:
            af = raw_area_fees.get(area_name)
            pricing_mode = "inherit"
            has_custom = False
            custom_fee_val = None
            extra_fee_val = 0.0
            eff_fee = gov_fee_rounded
            eff_free = bool(is_free or eff_fee == 0.0)

            if isinstance(af, dict):
                raw_mode = str(af.get("mode") or "").strip().lower()
                if raw_mode == "addon":
                    try:
                        ex = round(max(0.0, float(af.get("extra_fee_usd") or af.get("fee_usd") or 0.0)), 2)
                        pricing_mode = "addon"
                        has_custom = True
                        extra_fee_val = ex
                        custom_fee_val = ex
                        eff_fee = round(gov_fee_rounded + ex, 2)
                        eff_free = (eff_fee == 0.0)
                    except (TypeError, ValueError):
                        pass
                elif af.get("is_free") is True:
                    pricing_mode = "fixed"
                    has_custom = True
                    custom_fee_val = 0.0
                    eff_fee = 0.0
                    eff_free = True
                elif raw_mode in ("fixed", "") and af.get("fee_usd") is not None:
                    try:
                        c_val = round(max(0.0, float(af.get("fee_usd"))), 2)
                        pricing_mode = "fixed"
                        has_custom = True
                        custom_fee_val = c_val
                        eff_fee = c_val
                        eff_free = (eff_fee == 0.0)
                    except (TypeError, ValueError):
                        pass

            area_details.append({
                "name": area_name,
                "pricing_mode": pricing_mode,
                "has_custom_fee": has_custom,
                "gov_fee_usd": gov_fee_rounded,
                "extra_fee_usd": extra_fee_val,
                "custom_fee_usd": custom_fee_val,
                "effective_fee_usd": eff_fee,
                "effective_fee_syp": round(eff_fee * rate_val, 0),
                "is_free": eff_free,
            })

        out.append({
            "code": code,
            "name": g["name"],
            "fee_usd": gov_fee_rounded,
            "fee_syp": round(gov_fee_rounded * rate_val, 0),
            "is_free": is_free or gov_fee_rounded == 0.0,
            "is_aleppo": code == "aleppo",
            "same_day": code == "aleppo",
            "eta": eta,
            "enabled": enabled,
            "areas": areas_out,
            "area_details": area_details,
        })
    return out


def compute_delivery_shipping_details(governorate_raw, saved_overrides=None, area_raw=None):
    """
    Hierarchical Server-Authoritative Shipping Calculator:
      1. Resolves Governorate base fee & availability.
      2. Checks whether `area_raw` has an override:
         - mode == 'addon': Governorate base fee + Area extra fee
         - mode == 'fixed' / is_free: Final standalone Area fee
         - Otherwise ('inherit' or manual area): Inherits Governorate base fee
    Returns: (fee_usd: Decimal, canonical_gov: str, is_free: bool, eta: str, fee_source: str)
    """
    raw = str(governorate_raw or "").strip()
    if not raw:
        return Decimal("0.00"), "", False, "", "governorate"
    g = _GOV_BY_CODE.get(raw.lower()) or _GOV_BY_NAME.get(raw)
    if not g:
        for item in SYRIAN_GOVERNORATES:
            if item["name"] in raw or raw.lower() == item["code"]:
                g = item
                break
    if not g:
        return Decimal("0.00"), raw, False, "", "governorate"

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

    fee_source = "governorate"
    area_clean = str(area_raw or "").strip()
    if area_clean and isinstance(ov.get("area_fees"), dict):
        area_fees_map = ov.get("area_fees")
        af = area_fees_map.get(area_clean)
        if not af:
            for k, v in area_fees_map.items():
                if str(k).strip() == area_clean:
                    af = v
                    break
        if isinstance(af, dict):
            raw_mode = str(af.get("mode") or "").strip().lower()
            if raw_mode == "addon":
                try:
                    extra_dec = max(Decimal("0.00"), Decimal(str(af.get("extra_fee_usd") or af.get("fee_usd") or "0.00"))).quantize(Decimal("0.01"))
                    fee_usd = (fee_usd + extra_dec).quantize(Decimal("0.01"))
                    is_free = (fee_usd <= Decimal("0.00"))
                    fee_source = "area_addon"
                except Exception:
                    pass
            elif af.get("is_free") is True:
                fee_usd = Decimal("0.00")
                is_free = True
                fee_source = "area"
            elif af.get("fee_usd") is not None:
                try:
                    a_dec = Decimal(str(af.get("fee_usd"))).quantize(Decimal("0.01"))
                    if a_dec <= Decimal("0.00"):
                        fee_usd = Decimal("0.00")
                        is_free = True
                    else:
                        fee_usd = a_dec
                        is_free = False
                    fee_source = "area"
                except Exception:
                    pass

    eta = str(ov.get("eta") or g["default_eta"]).strip()
    return fee_usd.quantize(Decimal("0.01")), g["name"], is_free, eta, fee_source


def compute_governorate_shipping_fee(governorate_raw, saved_overrides=None, area_raw=None):
    """Backwards-compatible wrapper returning (fee_usd, canonical_gov, is_free, eta)."""
    fee_usd, canonical_gov, is_free, eta, _ = compute_delivery_shipping_details(
        governorate_raw, saved_overrides=saved_overrides, area_raw=area_raw
    )
    return fee_usd, canonical_gov, is_free, eta
