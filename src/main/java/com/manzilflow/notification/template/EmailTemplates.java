package com.manzilflow.notification.template;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.web.util.HtmlUtils;

/** Production-style HTML emails: one responsive layout, several bodies. Every value is escaped. */
public final class EmailTemplates {

    private static final String BRAND = "#1f4fd8";
    private static final Pattern SIX_DIGITS = Pattern.compile("\\b(\\d{6})\\b");

    private EmailTemplates() {}

    public record Mail(String subject, String html, String text) {}

    public static Mail otp(String message) {
        Matcher m = SIX_DIGITS.matcher(message);
        String code = m.find() ? m.group(1) : null;
        String body = p(e(message)) + (code == null ? "" : codeBox(code))
                + muted("Never share this code with anyone. ManzilFlow staff will never ask for it.");
        return new Mail("Your ManzilFlow sign-in code",
                layout("Your sign-in code", body, null, null), message);
    }

    public static Mail welcome(String name, String company, String role, String email,
                               String tempPassword, String loginUrl) {
        String body = p("Hi " + e(name) + ",")
                + p("<b>" + e(company) + "</b> has added you to ManzilFlow as <b>" + e(role) + "</b>.")
                + credentials(email, tempPassword)
                + p("For your security you will be asked to choose your own password the first "
                + "time you sign in. Sign-in also needs a one-time code that we email you.");
        String text = "Hi " + name + ",\n" + company + " added you to ManzilFlow as " + role
                + ".\nEmail: " + email + "\nTemporary password: " + tempPassword
                + "\nSign in: " + loginUrl + "\nYou will be asked to set your own password after signing in.";
        return new Mail("Welcome to " + company + " on ManzilFlow",
                layout("Welcome aboard", body, "Sign in to ManzilFlow", loginUrl), text);
    }

    public static Mail passwordReset(String name, String email, String tempPassword,
                                     String loginUrl) {
        String body = p("Hi " + e(name) + ",")
                + p("An administrator has reset your ManzilFlow password.")
                + credentials(email, tempPassword)
                + p("You will be asked to choose a new password right after you sign in. "
                + "If you did not expect this, contact your administrator.");
        String text = "Hi " + name + ",\nYour ManzilFlow password was reset by an administrator.\n"
                + "Email: " + email + "\nTemporary password: " + tempPassword
                + "\nSign in: " + loginUrl;
        return new Mail("Your ManzilFlow password was reset",
                layout("Password reset", body, "Sign in to ManzilFlow", loginUrl), text);
    }

    public static Mail shipmentInvitation(String company, String shipmentNumber, String code,
                                          String portalUrl) {
        String body = p("<b>" + e(company) + "</b> is sending you shipment <b>"
                + e(shipmentNumber) + "</b>.")
                + p("Create a free ManzilFlow account with this phone number, then enter the "
                + "one-time code below to link the shipment and follow it live.")
                + codeBox(code)
                + muted("The code is valid for a limited time and works only for this shipment.");
        String text = company + " is sending you shipment " + shipmentNumber
                + ". Link it to your ManzilFlow account with this one-time code: " + code
                + "\n" + portalUrl;
        return new Mail("Shipment " + shipmentNumber + " is on its way",
                layout("Track your shipment", body, "Open customer portal", portalUrl), text);
    }

    /** A short branded update with an optional button, used for Go order notifications. */
    public static Mail notice(String subject, String heading, String message,
                              String buttonLabel, String buttonUrl) {
        String body = p(e(message));
        return new Mail(subject, layout(heading, body, buttonLabel, buttonUrl),
                heading + "\n" + message + (buttonUrl == null ? "" : "\n" + buttonUrl));
    }

    private static String credentials(String email, String password) {
        return "<table role=\"presentation\" width=\"100%\" style=\"background:#f4f6fb;"
                + "border-radius:8px;margin:16px 0\"><tr><td style=\"padding:16px;font-size:15px;"
                + "color:#1b2333\">Email<br><b>" + e(email) + "</b><br><br>Temporary password<br>"
                + "<b style=\"font-family:Consolas,monospace;font-size:17px\">" + e(password)
                + "</b></td></tr></table>";
    }

    private static String codeBox(String code) {
        return "<div style=\"text-align:center;margin:20px 0\"><span style=\"display:inline-block;"
                + "font-family:Consolas,monospace;font-size:32px;letter-spacing:8px;font-weight:700;"
                + "color:" + BRAND + ";background:#eef2ff;border-radius:8px;padding:12px 22px\">"
                + e(code) + "</span></div>";
    }

    private static String layout(String title, String body, String buttonLabel, String buttonUrl) {
        String button = buttonLabel == null ? "" : "<div style=\"text-align:center;margin:24px 0 8px\">"
                + "<a href=\"" + e(buttonUrl) + "\" style=\"background:" + BRAND + ";color:#fff;"
                + "text-decoration:none;font-weight:600;padding:12px 28px;border-radius:8px;"
                + "display:inline-block\">" + e(buttonLabel) + "</a></div>";
        return "<!DOCTYPE html><html><body style=\"margin:0;background:#f4f6fb;font-family:"
                + "Segoe UI,Arial,sans-serif\"><table role=\"presentation\" width=\"100%\" "
                + "cellpadding=\"0\" cellspacing=\"0\"><tr><td align=\"center\" style=\"padding:24px 12px\">"
                + "<table role=\"presentation\" width=\"560\" style=\"max-width:560px;background:#fff;"
                + "border-radius:12px;overflow:hidden\"><tr><td style=\"background:" + BRAND
                + ";padding:20px 28px;color:#fff;font-size:20px;font-weight:700\">ManzilFlow</td></tr>"
                + "<tr><td style=\"padding:28px;color:#1b2333;font-size:15px;line-height:1.55\">"
                + "<h2 style=\"margin:0 0 14px;font-size:20px\">" + e(title) + "</h2>" + body + button
                + "</td></tr><tr><td style=\"padding:16px 28px;background:#f4f6fb;color:#6b7385;"
                + "font-size:12px\">Sent by ManzilFlow logistics. If this was not meant for you, "
                + "you can ignore this email.</td></tr></table></td></tr></table></body></html>";
    }

    private static String p(String html) {
        return "<p style=\"margin:0 0 12px\">" + html + "</p>";
    }

    private static String muted(String text) {
        return "<p style=\"margin:12px 0 0;color:#6b7385;font-size:13px\">" + e(text) + "</p>";
    }

    private static String e(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
