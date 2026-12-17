import logging
import random
import string
from datetime import timedelta
from django.utils import timezone
from apps.accounts.models import OTPToken
from apps.accounts.services import send_brevo_email

logger = logging.getLogger(__name__)

def generate_otp(user, purpose):
    """Generates a 6-digit OTP code and saves it."""
    # Invalidate old OTPs for this purpose
    OTPToken.objects.filter(user=user, purpose=purpose, is_used=False).update(is_used=True)
    
    code = ''.join(random.choices(string.digits, k=6))
    expires_at = timezone.now() + timedelta(minutes=10)
    
    token = OTPToken.objects.create(
        user=user,
        code=code,
        purpose=purpose,
        expires_at=expires_at
    )
    logger.info("OTP generated for user=%s purpose=%s", user.pk, purpose)
    return token

def send_otp_email(user, otp_token):
    """Sends the OTP code via email with the unified RAQAMIYAT email template."""
    from apps.common.email_templates import build_raqamiyat_email_html
    logger.info("Sending OTP email for user=%s purpose=%s", user.pk, otp_token.purpose)
    is_reg = otp_token.purpose == OTPToken.Purpose.REGISTRATION
    is_login = otp_token.purpose == OTPToken.Purpose.LOGIN
    subject = (
        f"{otp_token.code} — رمز تفعيل حسابك | رقميات"
        if is_reg
        else (f"{otp_token.code} — رمز تسجيل الدخول | رقميات" if is_login else f"{otp_token.code} — رمز التحقق | رقميات")
    )
    heading = "تفعيل حسابك الجديد" if is_reg else ("تأكيد تسجيل الدخول" if is_login else "تأكيد إعادة تعيين كلمة المرور")
    intro_html = (
        "أهلاً بك في متجر رقميات! استخدم الرمز التالي لتفعيل حسابك والبدء بالتسوق:"
        if is_reg
        else ("أدخل رمز التحقق التالي لتأكيد تسجيل الدخول إلى حسابك:" if is_login else "أدخل الرمز التالي لإعادة تعيين كلمة المرور:")
    )
    html_content = build_raqamiyat_email_html(
        badge_text="أمان الحساب",
        heading=heading,
        greeting_name=user.get_full_name() or user.email,
        intro_html=intro_html,
        otp_code=otp_token.code,
        preheader=f"{otp_token.code} هو رمز التحقق الخاص بك في رقميات",
    )
    return send_brevo_email(
        to_email=user.email,
        to_name=user.get_full_name() or user.email,
        subject=subject,
        html_content=html_content
    )

def verify_otp(user, code, purpose):
    """Verifies the OTP code."""
    otp = OTPToken.objects.filter(
        user=user, 
        code=code, 
        purpose=purpose, 
        is_used=False,
        expires_at__gt=timezone.now()
    ).first()
    
    if otp:
        otp.is_used = True
        otp.save(update_fields=["is_used", "updated_at"])
        return True
    return False
