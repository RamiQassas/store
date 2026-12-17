import uuid
from django.db import migrations, models
import django.db.models.deletion


def seed_default_legal_policies(apps, schema_editor):
    from apps.common.legal_defaults import LEGAL_DEFAULTS

    LegalPolicyConfig = apps.get_model("common", "LegalPolicyConfig")
    if not LegalPolicyConfig.objects.filter(store__isnull=True).exists():
        LegalPolicyConfig.objects.create(store=None, **LEGAL_DEFAULTS)


class Migration(migrations.Migration):

    dependencies = [
        ("common", "0025_testimonial_moderation_status"),
        ("stores", "0001_initial"),
    ]

    operations = [
        migrations.CreateModel(
            name="LegalPolicyConfig",
            fields=[
                ("id", models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("store_name", models.CharField(default="منصة رقميات | RAQAMIYAT", max_length=160, verbose_name="اسم المنصة")),
                ("legal_entity", models.CharField(default="مؤسسة رامي قصاص بن ماهر", max_length=160, verbose_name="الاسم التجاري / المؤسسة")),
                ("cr_number", models.CharField(default="98580", max_length=60, verbose_name="رقم السجل التجاري (س.ت حلب)")),
                ("center_address", models.CharField(default="حلب — الأنصاري الشرقي — جانب حلويات الأفراح", max_length=255, verbose_name="عنوان مركز رقميات")),
                ("mailing_address", models.CharField(default="حلب — الفرقان — مكتب المرن رقم 20 ضمن منطقة A", max_length=255, verbose_name="عنوان المراسلة")),
                ("map_url", models.URLField(default="https://maps.app.goo.gl/DhoKs6niQfkYPmKb9", max_length=300, verbose_name="رابط موقع المركز على الخريطة")),
                ("support_email", models.EmailField(default="raqamiyatapp@gmail.com", max_length=160, verbose_name="البريد الإلكتروني الرسمي")),
                ("about_us_title", models.CharField(blank=True, max_length=160, verbose_name="عنوان صفحة من نحن")),
                ("about_us_subtitle", models.TextField(blank=True, verbose_name="وصف مختصر (من نحن)")),
                ("about_us_body", models.TextField(blank=True, verbose_name="نص صفحة من نحن")),
                ("privacy_policy_title", models.CharField(blank=True, max_length=160, verbose_name="عنوان سياسة الخصوصية")),
                ("privacy_policy_subtitle", models.TextField(blank=True, verbose_name="وصف مختصر (الخصوصية)")),
                ("privacy_policy_body", models.TextField(blank=True, verbose_name="نص سياسة الخصوصية")),
                ("terms_of_service_title", models.CharField(blank=True, max_length=160, verbose_name="عنوان الشروط والأحكام")),
                ("terms_of_service_subtitle", models.TextField(blank=True, verbose_name="وصف مختصر (الشروط والأحكام)")),
                ("terms_of_service_body", models.TextField(blank=True, verbose_name="نص الشروط والأحكام")),
                ("delivery_policy_title", models.CharField(blank=True, max_length=160, verbose_name="عنوان سياسة الشحن والتوصيل")),
                ("delivery_policy_subtitle", models.TextField(blank=True, verbose_name="وصف مختصر (الشحن والتوصيل)")),
                ("delivery_policy_body", models.TextField(blank=True, verbose_name="نص سياسة الشحن والتوصيل")),
                ("refund_policy_title", models.CharField(blank=True, max_length=160, verbose_name="عنوان سياسة الاستبدال والاسترجاع")),
                ("refund_policy_subtitle", models.TextField(blank=True, verbose_name="وصف مختصر (الاستبدال والاسترجاع)")),
                ("refund_policy_body", models.TextField(blank=True, verbose_name="نص سياسة الاستبدال والاسترجاع")),
                ("store", models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.CASCADE, related_name="legal_policy_configs", to="stores.store", verbose_name="المتجر")),
            ],
            options={
                "verbose_name": "النصوص والسياسات القانونية",
                "verbose_name_plural": "النصوص والسياسات القانونية",
            },
        ),
        migrations.RunPython(seed_default_legal_policies, migrations.RunPython.noop),
    ]
