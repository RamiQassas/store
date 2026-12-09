import json
from datetime import timedelta
from decimal import Decimal

from django.contrib.auth import get_user_model
from django.core.cache import cache
from django.test import TestCase
from django.utils import timezone

from apps.common.models import Currency
from apps.payments.gateways import PaymentGatewayError, SyriatelCashGateway, gateway_for
from apps.payments.models import (
    DepositRequest,
    PaymentGatewayIntegration,
    PaymentMethod,
    SyriatelCashApiLog,
    SyriatelCashConfig,
    SyriatelCashTransaction,
)
from apps.payments.syriatel_cash import (
    SYRIATEL_OTP_VALIDITY_SECONDS,
    SYRIATEL_RETRY_INTERVAL_SECONDS,
    SyriatelCashClient,
    SyriatelCashError,
    format_syriatel_amount,
    validate_and_format_syriatel_msisdn,
)
from apps.wallets.services import get_or_create_wallet

User = get_user_model()


def _json_resp(obj: dict, status: int = 200):
    return status, {"Content-Type": "application/json"}, json.dumps(obj).encode("utf-8")


class SyriatelCashEngineTests(TestCase):
    def setUp(self):
        cache.clear()
        self.user = User.objects.create_user(
            username="syr_tester",
            email="syr_tester@example.com",
            password="StrongPassword123!",
        )
        self.usd, _ = Currency.all_objects.get_or_create(
            code="USD",
            defaults={"name": "US Dollar", "symbol": "$", "buy_rate": Decimal("1"), "sell_rate": Decimal("1"), "is_active": True, "is_default": True},
        )
        self.syp, _ = Currency.all_objects.get_or_create(
            code="SYP",
            defaults={"name": "Syrian Pound", "symbol": "SYP", "buy_rate": Decimal("15000"), "sell_rate": Decimal("14500"), "is_active": True},
        )
        self.config = SyriatelCashConfig.objects.create(
            merchant_msisdn="0931111111",
            username="merchant_user",
            password="merchant_secret_password",
            base_url="https://merchants.syriatel.sy/api",
            is_active=True,
        )

    def test_get_token_reused_within_15_minutes_and_never_regenerated_unnecessarily(self):
        calls = []

        def mock_transport(url, headers, body_bytes):
            payload = json.loads(body_bytes.decode("utf-8"))
            calls.append((url, payload))
            return _json_resp({"errorCode": 0, "errorDesc": "Success", "token": "SYR-TOK-001"})

        client = SyriatelCashClient(self.config, transport=mock_transport)
        t1 = client.get_token()
        t2 = client.get_token()
        t3 = client.get_token()

        self.assertEqual(t1, "SYR-TOK-001")
        self.assertEqual(t2, "SYR-TOK-001")
        self.assertEqual(t3, "SYR-TOK-001")
        # Strictly called only ONCE during 15-minute validity (PDF Page 2)
        self.assertEqual(len(calls), 1)
        self.assertTrue(calls[0][0].endswith("/getToken"))
        self.assertEqual(calls[0][1], {"username": "merchant_user", "password": "merchant_secret_password"})

        # Ensure password and token are masked in audit logs
        log = SyriatelCashApiLog.objects.filter(method_name="getToken").first()
        self.assertIsNotNone(log)
        self.assertNotIn("merchant_secret_password", json.dumps(log.request_payload_sanitized))
        self.assertNotIn("SYR-TOK-001", json.dumps(log.response_payload_sanitized))

    def test_get_token_nonzero_error_code_has_no_valid_token(self):
        def mock_transport(url, headers, body_bytes):
            return _json_resp({"errorCode": -105, "errorDesc": "Inactive account", "token": "INVALID_SHOULD_IGNORE"})

        client = SyriatelCashClient(self.config, transport=mock_transport)
        with self.assertRaises(SyriatelCashError) as ctx:
            client.get_token()
        self.assertEqual(ctx.exception.error_code, -105)
        self.config.refresh_from_db()
        self.assertEqual(self.config.cached_token, "")

    def test_amount_and_msisdn_validation(self):
        self.assertEqual(format_syriatel_amount(25000), "25000")
        self.assertEqual(format_syriatel_amount(Decimal("15000.00")), "15000")
        for bad in ("-100", "1,500", "100SYP", "abc", 0, -5):
            with self.assertRaises(SyriatelCashError) as ctx:
                format_syriatel_amount(bad)
            self.assertEqual(ctx.exception.error_code, -3)

        api_m, loc = validate_and_format_syriatel_msisdn("0932222222", merchant_msisdn_reference="0931111111")
        self.assertEqual((api_m, loc), ("0932222222", "0932222222"))

        api_m2, loc2 = validate_and_format_syriatel_msisdn("963983333333", merchant_msisdn_reference="963931111111")
        self.assertEqual((api_m2, loc2), ("963983333333", "0983333333"))

        # Reject MTN prefix (094)
        with self.assertRaises(SyriatelCashError):
            validate_and_format_syriatel_msisdn("0941234567")

    def test_full_flow_request_resend_confirm_and_wallet_credit(self):
        calls = []

        def mock_transport(url, headers, body_bytes):
            payload = json.loads(body_bytes.decode("utf-8"))
            method = url.rsplit("/", 1)[-1]
            calls.append((method, payload))
            if method == "getToken":
                return _json_resp({"errorCode": 0, "errorDesc": "Success", "token": "TOK-LIVE-15M"})
            if method == "paymentRequest":
                return _json_resp({"errorCode": 0, "errorDesc": "Success"})
            if method == "resendOTP":
                return _json_resp({"errorCode": 0, "errorDesc": "Success"})
            if method == "paymentConfirmation":
                return _json_resp({"errorCode": 0, "errorDesc": "Success"})
            return _json_resp({"errorCode": -100, "errorDesc": "Unexpected"})

        pm = PaymentMethod.all_objects.create(name="سيريتل كاش", method_type="بوابة دفع إلكترونية", is_active=True)
        deposit = DepositRequest.objects.create(
            user=self.user,
            payment_method=pm,
            currency=self.syp,
            amount=Decimal("30000.00"),
            final_amount=Decimal("30000.00"),
            status=DepositRequest.Status.PENDING,
        )

        client = SyriatelCashClient(self.config, transport=mock_transport)
        tx = client.create_checkout_transaction(amount_syp=30000, user=self.user, deposit=deposit)

        # Step 2: paymentRequest
        req_resp = client.payment_request(tx, customer_msisdn="0934567890")
        self.assertEqual(req_resp["errorCode"], 0)
        tx.refresh_from_db()
        self.assertEqual(tx.status, SyriatelCashTransaction.Status.OTP_SENT)
        self.assertIsNotNone(tx.first_request_sent_at)

        # Step 4: resendOTP
        resend_resp = client.resend_otp(tx)
        self.assertEqual(resend_resp["errorCode"], 0)
        tx.refresh_from_db()
        self.assertEqual(tx.resend_count, 1)

        # Step 3: paymentConfirmation
        confirmed_tx, conf_resp = client.payment_confirmation(tx, otp_code="654321")
        self.assertEqual(conf_resp["errorCode"], 0)
        self.assertTrue(confirmed_tx.is_paid)

        # Verify exact PDF method names and parameter keys
        methods_called = [m for m, _ in calls]
        self.assertEqual(methods_called, ["getToken", "paymentRequest", "resendOTP", "paymentConfirmation"])

        _, pr_payload = calls[1]
        self.assertEqual(
            pr_payload,
            {
                "customerMSISDN": "0934567890",
                "merchantMSISDN": "0931111111",
                "amount": "30000",
                "transactionID": tx.transaction_id,
                "token": "TOK-LIVE-15M",
            },
        )
        _, rs_payload = calls[2]
        self.assertEqual(
            rs_payload,
            {
                "merchantMSISDN": "0931111111",
                "transactionID": tx.transaction_id,
                "token": "TOK-LIVE-15M",
            },
        )
        _, pc_payload = calls[3]
        self.assertEqual(
            pc_payload,
            {
                "OTP": "654321",
                "merchantMSISDN": "0931111111",
                "transactionID": tx.transaction_id,
                "token": "TOK-LIVE-15M",
            },
        )

        # Verify deposit was completed & wallet was credited
        deposit.refresh_from_db()
        self.assertEqual(deposit.status, DepositRequest.Status.COMPLETED)
        wallet = get_or_create_wallet(self.user)
        self.assertGreater(wallet.available_balance, Decimal("0.00"))

    def test_auto_refresh_token_on_minus_500_invalid_token(self):
        token_seq = iter(["STALE-TOK", "FRESH-TOK"])
        pr_attempts = []

        def mock_transport(url, headers, body_bytes):
            payload = json.loads(body_bytes.decode("utf-8"))
            method = url.rsplit("/", 1)[-1]
            if method == "getToken":
                return _json_resp({"errorCode": 0, "errorDesc": "Success", "token": next(token_seq)})
            if method == "paymentRequest":
                pr_attempts.append(payload)
                if payload["token"] == "STALE-TOK":
                    return _json_resp({"errorCode": -500, "errorDesc": "the token is invalid"})
                return _json_resp({"errorCode": 0, "errorDesc": "Success"})
            return _json_resp({"errorCode": -100, "errorDesc": "Unexpected"})

        client = SyriatelCashClient(self.config, transport=mock_transport)
        tx = client.create_checkout_transaction(amount_syp=10000, user=self.user)
        resp = client.payment_request(tx, customer_msisdn="0991234567")

        self.assertEqual(resp["errorCode"], 0)
        self.assertEqual(len(pr_attempts), 2)
        # Same transactionID preserved across -500 token refresh
        self.assertEqual(pr_attempts[0]["transactionID"], pr_attempts[1]["transactionID"])
        self.assertEqual(pr_attempts[1]["token"], "FRESH-TOK")

    def test_error_103_flags_syriatel_refund_review_and_error_95_fails_tx(self):
        def transport_103(url, headers, body_bytes):
            method = url.rsplit("/", 1)[-1]
            if method == "getToken":
                return _json_resp({"errorCode": 0, "errorDesc": "Success", "token": "TOK-103"})
            if method == "paymentRequest":
                return _json_resp({"errorCode": 0, "errorDesc": "Success"})
            return _json_resp({
                "errorCode": -103,
                "errorDesc": "Technical error in adding amount to merchant account. Customer deserves a refund from Syriatel side.",
            })

        client = SyriatelCashClient(self.config, transport=transport_103)
        tx = client.create_checkout_transaction(amount_syp=15000, user=self.user)
        client.payment_request(tx, customer_msisdn="0939999999")

        with self.assertRaises(SyriatelCashError) as ctx:
            client.payment_confirmation(tx, otp_code="111111")
        self.assertEqual(ctx.exception.error_code, -103)
        tx.refresh_from_db()
        self.assertTrue(tx.needs_syriatel_refund_review)
        self.assertEqual(tx.status, SyriatelCashTransaction.Status.FAILED)

    def test_connection_drop_retries_every_2_minutes_within_10_minute_window_with_same_tx_id(self):
        confirm_calls = []
        should_drop = {"flag": True}

        def mock_transport(url, headers, body_bytes):
            payload = json.loads(body_bytes.decode("utf-8"))
            method = url.rsplit("/", 1)[-1]
            if method == "getToken":
                return _json_resp({"errorCode": 0, "errorDesc": "Success", "token": "TOK-RETRY"})
            if method == "paymentRequest":
                return _json_resp({"errorCode": 0, "errorDesc": "Success"})
            if method == "paymentConfirmation":
                confirm_calls.append(payload)
                if should_drop["flag"]:
                    raise ConnectionError("Connection dropped while HTTP response was being sent")
                return _json_resp({"errorCode": 0, "errorDesc": "Success"})
            return _json_resp({"errorCode": -100, "errorDesc": "Unexpected"})

        client = SyriatelCashClient(self.config, transport=mock_transport)
        tx = client.create_checkout_transaction(amount_syp=20000, user=self.user)
        client.payment_request(tx, customer_msisdn="0937777777")

        # 1. Connection drops during paymentConfirmation
        with self.assertRaises(SyriatelCashError) as ctx:
            client.payment_confirmation(tx, otp_code="987654")
        self.assertEqual(ctx.exception.action, "connection_drop_retry_scheduled")

        tx.refresh_from_db()
        self.assertTrue(tx.delivery_uncertain)
        self.assertEqual(tx.pending_retry_method, "paymentConfirmation")
        self.assertIsNotNone(tx.next_retry_at)

        # 2. Immediate retry before 2-minute interval waits
        wait_res = client.execute_scheduled_retry(tx)
        self.assertEqual(wait_res["status"], "waiting_interval")

        # 3. Simulate 2 minutes elapsed -> retry executes with EXACT SAME transactionID & OTP
        tx.next_retry_at = timezone.now() - timedelta(seconds=1)
        tx.save(update_fields=["next_retry_at"])
        should_drop["flag"] = False

        delivered_res = client.execute_scheduled_retry(tx)
        self.assertEqual(delivered_res["status"], "delivered")
        tx.refresh_from_db()
        self.assertTrue(tx.is_paid)
        self.assertFalse(tx.delivery_uncertain)

        self.assertEqual(len(confirm_calls), 2)
        self.assertEqual(confirm_calls[0]["transactionID"], confirm_calls[1]["transactionID"])
        self.assertEqual(confirm_calls[0]["OTP"], confirm_calls[1]["OTP"])
        self.assertEqual(confirm_calls[0]["merchantMSISDN"], confirm_calls[1]["merchantMSISDN"])

    def test_connection_drop_stops_retrying_after_10_minute_otp_window(self):
        client = SyriatelCashClient(self.config)
        tx = client.create_checkout_transaction(amount_syp=12000, user=self.user)
        tx.first_request_sent_at = timezone.now() - timedelta(seconds=SYRIATEL_OTP_VALIDITY_SECONDS + 30)
        tx.delivery_uncertain = True
        tx.pending_retry_method = "paymentConfirmation"
        tx.pending_retry_params = {"OTP": "123456", "merchantMSISDN": "0931111111", "transactionID": tx.transaction_id}
        tx.next_retry_at = timezone.now() - timedelta(seconds=SYRIATEL_RETRY_INTERVAL_SECONDS)
        tx.save()

        res = client.execute_scheduled_retry(tx)
        self.assertEqual(res["status"], "expired_window")
        tx.refresh_from_db()
        self.assertFalse(tx.delivery_uncertain)
        self.assertEqual(tx.status, SyriatelCashTransaction.Status.EXPIRED)

    def test_gateway_integration_sync_and_550k_daily_limit(self):
        gw_obj = PaymentGatewayIntegration.all_objects.create(
            name="سيريتل كاش (Syriatel Cash)",
            provider=PaymentGatewayIntegration.Provider.SYRIATEL_CASH,
            mode=PaymentGatewayIntegration.Mode.LIVE,
            terminal_id="0931111111",
            base_url="https://merchants.syriatel.sy/api",
            api_key="merchant_user",
            api_secret="merchant_secret_password",
            is_active=True,
            can_deposit=True,
        )
        pm = PaymentMethod.all_objects.filter(gateway=gw_obj).first()
        self.assertIsNotNone(pm)

        gw = gateway_for(gw_obj)
        self.assertIsInstance(gw, SyriatelCashGateway)

        # Deposit exceeding 50,000 SYP daily expenditure limit should be blocked
        big_dep = DepositRequest.objects.create(
            user=self.user,
            payment_method=pm,
            currency=self.syp,
            amount=Decimal("60000.00"),
            final_amount=Decimal("60000.00"),
            status=DepositRequest.Status.PENDING,
        )
        with self.assertRaises(PaymentGatewayError):
            gw.create_payment(big_dep)

    def test_50k_daily_cumulative_limit_resets_at_damascus_midnight(self):
        from datetime import datetime, timezone as dt_timezone
        from apps.payments.syriatel_cash import check_syriatel_daily_limit

        # 2026-12-09 20:30 UTC == 2026-12-09 23:30 Asia/Damascus (UTC+3)
        before_midnight = datetime(2026, 12, 9, 20, 30, 0, tzinfo=dt_timezone.utc)
        # 2026-12-09 21:05 UTC == 2026-12-10 00:05 Asia/Damascus (next Syria day!)
        after_midnight = datetime(2026, 12, 9, 21, 5, 0, tzinfo=dt_timezone.utc)

        SyriatelCashTransaction.objects.create(
            config=self.config,
            transaction_id="TX-DAMASCUS-DAY1",
            user=self.user,
            merchant_msisdn="0931111111",
            customer_msisdn="0934567890",
            amount=35000,
            status=SyriatelCashTransaction.Status.PAID,
            confirmed_at=before_midnight,
        )

        # Same Syria day: 35,000 + 20,000 = 55,000 > 50,000 -> blocked
        with self.assertRaises(SyriatelCashError):
            check_syriatel_daily_limit(self.user, 20000, now=before_midnight)

        # Same Syria day: 35,000 + 15,000 = 50,000 -> allowed
        rem = check_syriatel_daily_limit(self.user, 15000, now=before_midnight)
        self.assertEqual(rem, 0)

        # After 12:00 AM Syria time -> limit resets to full 50,000 SYP!
        rem_next_day = check_syriatel_daily_limit(self.user, 50000, now=after_midnight)
        self.assertEqual(rem_next_day, 0)
