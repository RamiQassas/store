from django.db import migrations


def normalize_empty_phones(apps, schema_editor):
    User = apps.get_model("accounts", "User")
    User.objects.using(schema_editor.connection.alias).filter(phone="").update(phone=None)


class Migration(migrations.Migration):

    dependencies = [
        ("accounts", "0044_user_custom_permissions_user_otp_exempt"),
    ]

    operations = [
        migrations.RunPython(normalize_empty_phones, migrations.RunPython.noop),
    ]
