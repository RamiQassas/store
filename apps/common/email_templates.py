"""
Unified Apple-minimalist Obsidian + Electric Blue Email Templates for RAQAMIYAT.
Table-based HTML layout for maximum compatibility across Gmail Android, iOS Mail, and Outlook.
"""
from html import escape as _esc


def build_raqamiyat_email_html(
    *,
    brand_title: str = "رقميات | RAQAMIYAT",
    store_name: str = "رقميات",
    badge_text: str = "أمان الحساب",
    heading: str,
    greeting_name: str = "",
    intro_html: str,
    otp_code: str = "",
    otp_label: str = "رمز التحقق المؤقت",
    cta_text: str = "",
    cta_url: str = "",
    secondary_note: str = "هذا الرمز صالح لمدة 10 دقائق فقط — لا تشاركه مع أي شخص حفاظاً على أمان حسابك.",
    security_alert: str = "إذا لم تقم بهذا الطلب بنفسك، يمكنك تجاهل هذه الرسالة بأمان أو تغيير كلمة المرور فوراً.",
    preheader: str = "",
    json_ld_script: str = "",
) -> str:
    safe_brand = _esc(brand_title or "رقميات | RAQAMIYAT")
    safe_store = _esc(store_name or "رقميات")
    safe_badge = _esc(badge_text or "")
    safe_heading = _esc(heading)
    safe_preheader = _esc(preheader or heading)
    greet_block = ""
    if greeting_name:
        greet_block = (
            f'<p style="margin:0 0 12px;font-size:15px;line-height:1.7;color:#0f172a;">'
            f'مرحباً <strong style="color:#020617;">{_esc(greeting_name)}</strong>،</p>'
        )

    otp_block = ""
    if otp_code:
        clean_code = _esc(str(otp_code).strip())
        otp_block = f"""
        <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="margin:22px 0;">
          <tr>
            <td align="center" style="background-color:#f8fafc;border:1px solid #dbe3ef;border-radius:16px;padding:24px 16px;">
              <div style="font-size:12px;font-weight:700;color:#475569;margin-bottom:12px;">{_esc(otp_label)}</div>
              <table role="presentation" cellpadding="0" cellspacing="0" border="0" align="center">
                <tr>
                  <td align="center" style="background-color:#0b1220;border:2px solid #0a84ff;border-radius:14px;padding:14px 28px;">
                    <span dir="ltr" style="display:inline-block;font-family:'SFMono-Regular',Consolas,'Courier New',monospace;font-size:32px;font-weight:900;letter-spacing:8px;color:#ffffff;line-height:1.2;user-select:all;-webkit-user-select:all;">{clean_code}</span>
                  </td>
                </tr>
              </table>
              <div style="margin-top:12px;font-size:12px;color:#64748b;line-height:1.6;">يمكنك نسخ الرمز مباشرة من إشعار البريد أو بالضغط المطوّل عليه</div>
            </td>
          </tr>
        </table>
        """

    cta_block = ""
    if cta_text and cta_url:
        cta_block = f"""
        <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="margin:20px 0 8px;">
          <tr>
            <td align="center">
              <a href="{_esc(cta_url)}" target="_blank" style="display:inline-block;background-color:#0057ff;color:#ffffff;text-decoration:none;font-size:14px;font-weight:700;padding:13px 30px;border-radius:999px;line-height:1.3;">{_esc(cta_text)}</a>
            </td>
          </tr>
        </table>
        """

    sec_note_block = ""
    if secondary_note:
        sec_note_block = (
            f'<p style="margin:14px 0 0;font-size:12.5px;line-height:1.7;color:#64748b;text-align:center;">'
            f'{_esc(secondary_note)}</p>'
        )

    alert_block = ""
    if security_alert:
        alert_block = f"""
        <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="margin-top:20px;">
          <tr>
            <td style="background-color:#f8fafc;border-right:3px solid #0a84ff;border-radius:10px;padding:12px 14px;font-size:12px;line-height:1.7;color:#475569;">
              <strong style="color:#0f172a;">ملاحظة أمان:</strong> {_esc(security_alert)}
            </td>
          </tr>
        </table>
        """

    return f"""<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1.0" />
  <meta name="color-scheme" content="light" />
  <meta name="supported-color-schemes" content="light" />
  <title>{safe_heading} — {safe_store}</title>
  {json_ld_script}
</head>
<body style="margin:0;padding:0;background-color:#eef2f7;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Tahoma,Arial,sans-serif;direction:rtl;">
  <div style="display:none!important;visibility:hidden;mso-hide:all;font-size:1px;color:#eef2f7;line-height:1px;max-height:0;max-width:0;opacity:0;overflow:hidden;">{safe_preheader}</div>

  <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="background-color:#eef2f7;padding:24px 12px;">
    <tr>
      <td align="center">
        <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="max-width:540px;background-color:#ffffff;border-radius:22px;overflow:hidden;border:1px solid #dbe3ef;box-shadow:0 10px 30px rgba(11,18,32,0.08);">
          <!-- Obsidian Brand Header -->
          <tr>
            <td align="center" style="background-color:#0b1220;padding:26px 24px 22px;border-bottom:2px solid #0a84ff;">
              <div style="display:inline-block;padding:5px 14px;border-radius:999px;background-color:rgba(10,132,255,0.16);border:1px solid rgba(90,200,250,0.35);color:#60b2ff;font-size:11px;font-weight:700;margin-bottom:10px;">{safe_badge}</div>
              <div style="font-size:24px;font-weight:900;color:#ffffff;letter-spacing:0.3px;margin:0;">{safe_brand}</div>
              <div style="font-size:12px;color:#94a3b8;margin-top:4px;">متجر التكنولوجيا والإلكترونيات الموثوق</div>
            </td>
          </tr>

          <!-- Main Content -->
          <tr>
            <td dir="rtl" style="padding:28px 24px 24px;text-align:right;color:#0f172a;">
              <h1 style="margin:0 0 14px;font-size:19px;font-weight:800;color:#0b1220;line-height:1.4;">{safe_heading}</h1>
              {greet_block}
              <div style="font-size:14.5px;line-height:1.8;color:#334155;">{intro_html}</div>
              {otp_block}
              {cta_block}
              {sec_note_block}
              {alert_block}
            </td>
          </tr>

          <!-- Clean Footer -->
          <tr>
            <td align="center" style="background-color:#f8fafc;border-top:1px solid #e2e8f0;padding:18px 20px;text-align:center;">
              <p style="margin:0 0 6px;font-size:12px;color:#64748b;">تحتاج مساعدة؟ تواصل معنا على <a href="mailto:raqamiyatapp@gmail.com" style="color:#0057ff;text-decoration:none;font-weight:700;">raqamiyatapp@gmail.com</a></p>
              <p style="margin:0;font-size:11px;color:#94a3b8;">© 2026 متجر {safe_store} — جميع الحقوق محفوظة</p>
            </td>
          </tr>
        </table>
      </td>
    </tr>
  </table>
</body>
</html>"""
