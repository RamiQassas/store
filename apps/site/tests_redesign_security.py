from decimal import Decimal
from django.contrib.auth import get_user_model
from django.test import Client, TestCase
from django.urls import reverse

from apps.catalog.models import Category, Product, ProductVariant
from apps.orders.models import Order
from apps.support.models import ChatRoom


class RedesignAndSecurityRegressionTests(TestCase):
    def setUp(self):
        self.client = Client()
        User = get_user_model()
        self.user_a = User.objects.create_user(
            username="user_a_test",
            email="usera@example.com",
            password="StrongPassword123!",
            first_name="أحمد",
            email_verified=True,
        )
        self.user_b = User.objects.create_user(
            username="user_b_test",
            email="userb@example.com",
            password="StrongPassword123!",
            first_name="سالم",
            email_verified=True,
        )
        self.cat = Category.objects.create(name="هواتف ذكية", is_active=True)
        self.prod = Product.objects.create(
            name="iPhone 16 Pro Max",
            category=self.cat,
            is_active=True,
            description="هاتف تقني أصلي بضمان معتمد",
        )
        self.variant = ProductVariant.objects.create(
            product=self.prod,
            name="256GB",
            sku="IP16PM-256",
            price=Decimal("1199.00"),
            is_active=True,
        )
        self.order_a = Order.objects.create(
            customer=self.user_a,
            total_amount=Decimal("1199.00"),
        )

    def test_public_pages_render_with_design_system(self):
        for url_name in ("home", "catalog", "privacy_policy", "terms_of_service", "refund_policy", "contact"):
            resp = self.client.get(reverse(url_name))
            self.assertEqual(resp.status_code, 200, f"Failed {url_name}")
            html = resp.content.decode("utf-8")
            self.assertIn("raqamiyat_ds.css", html)
            self.assertIn("raqamiyat_ui.js", html)

    def test_auth_pages_render_with_design_system(self):
        for url_name in ("site_login", "site_register", "site_forgot_password"):
            resp = self.client.get(reverse(url_name))
            self.assertEqual(resp.status_code, 200, f"Failed {url_name}")
            html = resp.content.decode("utf-8")
            self.assertIn("raqamiyat_ds.css", html)

    def test_instant_search_suggest_and_sqli_safety(self):
        resp = self.client.get(reverse("api_site_search_suggest"), {"q": "iPhone"})
        self.assertEqual(resp.status_code, 200)
        data = resp.json()
        self.assertTrue(any("iPhone 16 Pro Max" in r["name"] for r in data["results"]))

        sqli_resp = self.client.get(reverse("api_site_search_suggest"), {"q": "' OR 1=1 -- <script>"})
        self.assertEqual(sqli_resp.status_code, 200)
        self.assertEqual(sqli_resp.json()["results"], [])

    def test_legal_api_exact_sync_and_email(self):
        resp = self.client.get(reverse("api_app_legal_pages"))
        self.assertEqual(resp.status_code, 200)
        data = resp.json()
        self.assertEqual(data["support_email"], "raqamiyatapp@gmail.com")
        self.assertIn("سياسة الخصوصية", data["privacy_policy"])
        self.assertIn("شروط الخدمة", data["terms_of_service"])
        self.assertIn("سياسة الاستبدال", data["refund_policy"])

    def test_idor_protection_on_orders(self):
        self.client.force_login(self.user_b, backend="apps.stores.auth_backend.TenantModelBackend")
        resp_detail = self.client.get(reverse("dashboard_order_detail", args=[self.order_a.id]))
        self.assertEqual(resp_detail.status_code, 404)
        resp_inv = self.client.get(reverse("dashboard_order_invoice", args=[self.order_a.id]))
        self.assertEqual(resp_inv.status_code, 404)

    def test_support_chat_auth_and_csrf_close_protection(self):
        unauth_post = self.client.post(
            reverse("api_app_support_chat"),
            data='{"text": "hello"}',
            content_type="application/json",
        )
        self.assertEqual(unauth_post.status_code, 401)

        room = ChatRoom.objects.create(user=self.user_a, subject="Test Room")
        self.client.force_login(self.user_a, backend="apps.stores.auth_backend.TenantModelBackend")
        # GET must NOT close room (CSRF protection)
        self.client.get(reverse("close_chat", args=[room.id]))
        room.refresh_from_db()
        self.assertNotEqual(room.status, ChatRoom.Status.CLOSED)
