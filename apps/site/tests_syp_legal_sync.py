from decimal import Decimal
from django.contrib.auth import get_user_model
from django.test import TestCase
from django.urls import reverse

from apps.common.models import Currency, LegalPolicyConfig
from apps.payments.models import DepositRequest, PaymentMethod
from apps.payments.views_shamcash import _complete_successful_shamcash_deposit
from apps.wallets.services import get_or_create_wallet

User = get_user_model()


class SypOnlyAndLegalCmsTests(TestCase):
    def setUp(self):
        self.usd, _ = Currency.all_objects.get_or_create(
            code="USD",
            defaults={
                "name": "US Dollar",
                "symbol": "$",
                "buy_rate": Decimal("1"),
                "sell_rate": Decimal("1"),
                "is_active": True,
                "is_default": False,
            },
        )
        self.syp, _ = Currency.all_objects.get_or_create(
            code="SYP",
            defaults={
                "name": "Syrian Pound",
                "symbol": "ل.س",
                "buy_rate": Decimal("15000"),
                "sell_rate": Decimal("14800"),
                "is_active": True,
                "is_default": True,
            },
        )
        self.user = User.objects.create_user(
            username="syp_customer",
            email="syp_customer@example.com",
            password="StrongPassword123!",
            preferred_currency=self.usd,
        )
        self.admin = User.objects.create_superuser(
            username="syp_admin",
            email="syp_admin@example.com",
            password="StrongAdminPassword123!",
        )

    def test_storefront_enforces_syp_and_hides_currency_switcher(self):
        self.client.force_login(self.user)
        home_resp = self.client.get(reverse("home"))
        self.assertEqual(home_resp.status_code, 200)
        html = home_resp.content.decode("utf-8")
        self.assertNotIn('aria-label="اختيار العملة"', html)

        wallet_resp = self.client.get(reverse("dashboard_wallet"))
        self.assertEqual(wallet_resp.status_code, 200)
        self.assertEqual(wallet_resp.context["CURRENCY"].code, "SYP")

        self.client.logout()
        reg_resp = self.client.get(reverse("site_register"))
        self.assertEqual(reg_resp.status_code, 200)
        self.assertNotIn('name="preferred_currency"', reg_resp.content.decode("utf-8"))

        # Even calling /set-currency/?currency=USD keeps customer session on SYP
        self.client.force_login(self.user)
        self.client.post(reverse("set_currency"), {"currency": "USD"})
        dep_resp = self.client.get(reverse("dashboard_deposits"))
        self.assertEqual(dep_resp.context["CURRENCY"].code, "SYP")

    def test_shamcash_usd_deposit_converts_and_displays_strictly_in_syp(self):
        pm = PaymentMethod.all_objects.create(
            name="شام كاش",
            method_type="بوابة دفع إلكترونية",
            is_active=True,
            can_deposit=True,
        )
        dep = DepositRequest.objects.create(
            user=self.user,
            payment_method=pm,
            currency=self.usd,
            amount=Decimal("10.00"),
            final_amount=Decimal("10.00"),
            gateway_payment_id="DEP-TEST-USD-SYP",
            status=DepositRequest.Status.PENDING,
        )
        ok = _complete_successful_shamcash_deposit(dep, "TRAN-9988", {"statusId": 4})
        self.assertTrue(ok)

        wallet = get_or_create_wallet(self.user)
        self.assertGreater(wallet.available_balance, Decimal("0.00"))

        self.client.force_login(self.user)
        w_api = self.client.get("/api/app/wallet/")
        self.assertEqual(w_api.status_code, 200)
        payload = w_api.json()
        self.assertEqual(payload["balance_syp"], 150000.0)
        self.assertTrue(len(payload["recent_transactions"]) >= 1)
        tx = payload["recent_transactions"][0]
        self.assertEqual(tx["currency"], "SYP")
        self.assertEqual(tx["amount_syp"], 150000.0)

        w_html = self.client.get(reverse("dashboard_wallet")).content.decode("utf-8")
        self.assertIn("150,000", w_html)

    def test_admin_legal_policies_cms_syncs_web_and_android_api(self):
        self.client.force_login(self.admin)
        custom_privacy = "1. التعديل الإداري للخصوصية\n• بند مخصص متزامن للموقع والتطبيق."
        post_data = {
            "legal_entity": "مؤسسة رامي قصاص بن ماهر",
            "cr_number": "98580",
            "store_name": "منصة رقميات | RAQAMIYAT",
            "center_address": "حلب — الأنصاري الشرقي — جانب حلويات الأفراح",
            "mailing_address": "حلب — الفرقان — مكتب المرن رقم 20 ضمن منطقة A",
            "support_email": "raqamiyatapp@gmail.com",
            "map_url": "https://maps.app.goo.gl/DhoKs6niQfkYPmKb9",
            "about_us_title": "من نحن المحدث",
            "about_us_subtitle": "تعريف محدث",
            "about_us_body": "1. نص تجريبي\n• نقطة أولى",
            "privacy_policy_title": "سياسة الخصوصية المحدثة",
            "privacy_policy_subtitle": "وصف خصوصية محدث",
            "privacy_policy_body": custom_privacy,
            "terms_of_service_title": "الشروط والأحكام",
            "terms_of_service_subtitle": "شروط البيع",
            "terms_of_service_body": "1. بند أول\nفقرة نظامية",
            "delivery_policy_title": "سياسة الشحن والتوصيل",
            "delivery_policy_subtitle": "وصف التوصيل",
            "delivery_policy_body": "1. توصيل مجاني في حلب",
            "refund_policy_title": "سياسة الاستبدال والاسترجاع",
            "refund_policy_subtitle": "وصف الاسترجاع",
            "refund_policy_body": "1. شروط المرتجع",
        }
        res = self.client.post(reverse("control_legal_policies"), post_data)
        self.assertEqual(res.status_code, 302)

        web_priv = self.client.get(reverse("privacy_policy")).content.decode("utf-8")
        self.assertIn("سياسة الخصوصية المحدثة", web_priv)
        self.assertIn("بند مخصص متزامن للموقع والتطبيق.", web_priv)

        api_legal = self.client.get("/api/app/legal/").json()
        self.assertEqual(api_legal["status"], "success")
        self.assertIn("سياسة الخصوصية المحدثة", api_legal["privacy_policy"])
        self.assertIn("بند مخصص متزامن للموقع والتطبيق.", api_legal["privacy_policy"])

        # Reset defaults works cleanly
        rst = self.client.post(reverse("control_legal_policies"), {"action": "reset_defaults"})
        self.assertEqual(rst.status_code, 302)
        cfg = LegalPolicyConfig.get_settings()
        self.assertEqual(cfg.privacy_policy_title, "سياسة الخصوصية")
