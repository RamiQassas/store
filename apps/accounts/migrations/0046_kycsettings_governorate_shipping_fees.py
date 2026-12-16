from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ("accounts", "0045_normalize_empty_user_phones"),
    ]

    operations = [
        migrations.AddField(
            model_name="kycsettings",
            name="governorate_shipping_fees",
            field=models.JSONField(
                blank=True,
                default=dict,
                help_text='{"aleppo": {"fee_usd": 0, "is_free": true, "eta": "..."}}',
                verbose_name="رسوم التوصيل حسب المحافظة",
            ),
        ),
    ]
