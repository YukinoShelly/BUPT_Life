package com.mokui.buplife.campus;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class CampusClient {
    private static final String ORIGIN = "https://jwglweixin.bupt.edu.cn";
    private static final String API = ORIGIN + "/bjyddx";
    private static final String FRONTEND_PASSWORD_FORMAT_KEY = "qzkj1kjghd=876&*";
    private static final int MAX_BODY_BYTES = 4 * 1024 * 1024;
    private static final Pattern EXPIRED_SESSION = Pattern.compile("请(?:先|重新)登录|尚未登录|未登录|"
            + "登录(?:状态)?(?:已)?(?:失效|过期|超时)|token\\s*(?:已)?(?:失效|过期|无效)|"
            + "(?:expired|invalid) token|token\\s+(?:is\\s+)?(?:expired|invalid)", Pattern.CASE_INSENSITIVE);

    static final class Failure extends Exception {
        final boolean needsLogin;
        final boolean captcha;
        final String captchaData;
        final String captchaImage;

        Failure(String message, boolean needsLogin, boolean captcha) {
            this(message, needsLogin, captcha, "", "");
        }

        Failure(String message, boolean needsLogin, boolean captcha, String captchaData, String captchaImage) {
            super(message);
            this.needsLogin = needsLogin;
            this.captcha = captcha;
            this.captchaData = captchaData;
            this.captchaImage = captchaImage;
        }
    }

    private CampusClient() {
    }

    static JSONObject login(String user, String password, String captchaData, String codeVal) throws Failure {
        String encoded = encodePassword(password);
        return request("/login", "", true,
                "userNo", user, "pwd", encoded, "encode", "1", "captchaData", captchaData, "codeVal", codeVal);
    }

    static JSONObject exams(String token) throws Failure {
        return request("/student/examinationArrangement", token, false);
    }

    static JSONObject classrooms(String token, String campusId) throws Failure {
        return request("/todayClassrooms", token, false, "campusId", campusId);
    }

    static JSONObject schoolTerm(String token) throws Failure {
        return request("/currentTerm", token, false);
    }

    static JSONObject grades(String token, String semester) throws Failure {
        return request("/student/termGPA", token, false, "semester", semester);
    }

    static JSONObject weeks(String token) throws Failure {
        return request("/teachingWeek", token, false);
    }

    static JSONObject timetable(String token, int week) throws Failure {
        return timetable(token, week, "");
    }

    static JSONObject timetable(String token, int week, String mode) throws Failure {
        return request("/student/curriculum", token, false, "week", Integer.toString(week), "kbjcmsid", mode);
    }

    static String defaultTimetableMode(String token) throws Failure {
        return readDefaultTimetableMode(request("/Get_sjkbms", token, false));
    }

    static String readDefaultTimetableMode(JSONObject response) throws Failure {
        JSONArray modes = response.optJSONArray("data");
        if (modes == null) {
            throw new Failure("学校未返回可识别的课表时间模式。", false, false);
        }
        String selected = "";
        for (int i = 0; i < modes.length(); i++) {
            JSONObject mode = modes.optJSONObject(i);
            if (!"1".equals(CampusData.value(mode, "mrms"))) {
                continue;
            }
            String id = CampusData.value(mode, "kbjcmsid");
            if (id.isEmpty() || (!selected.isEmpty() && !selected.equals(id))) {
                throw new Failure("学校返回的默认课表时间模式不明确。", false, false);
            }
            selected = id;
        }
        return selected;
    }

    static String encodePassword(String password) throws Failure {
        try {
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(
                    FRONTEND_PASSWORD_FORMAT_KEY.getBytes(StandardCharsets.UTF_8), "AES"));
            byte[] encrypted = cipher.doFinal(jsonString(password).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(Base64.getEncoder().encode(encrypted));
        } catch (GeneralSecurityException exception) {
            throw new Failure("设备无法完成移动教务登录编码。", false, false);
        }
    }

    private static String jsonString(String value) {
        StringBuilder json = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char item = value.charAt(i);
            switch (item) {
                case '"': json.append("\\\""); break;
                case '\\': json.append("\\\\"); break;
                case '\b': json.append("\\b"); break;
                case '\f': json.append("\\f"); break;
                case '\n': json.append("\\n"); break;
                case '\r': json.append("\\r"); break;
                case '\t': json.append("\\t"); break;
                default:
                    if (Character.isHighSurrogate(item) && i + 1 < value.length()
                            && Character.isLowSurrogate(value.charAt(i + 1))) {
                        json.append(item).append(value.charAt(++i));
                    } else if (item < 32 || Character.isSurrogate(item)) {
                        String hex = Integer.toHexString(item);
                        json.append("\\u").append("0000", 0, 4 - hex.length()).append(hex);
                    } else {
                        json.append(item);
                    }
            }
        }
        return json.append('"').toString();
    }

    private static JSONObject request(String path, String token, boolean login, String... arguments) throws Failure {
        HttpsURLConnection link = null;
        try {
            StringBuilder target = new StringBuilder(API).append(path);
            char delimiter = '?';
            for (int i = 0; i < arguments.length; i += 2) {
                String value = arguments[i + 1];
                if (value != null && (!value.isEmpty() || login)) {
                    target.append(delimiter).append(arguments[i]).append('=').append(URLEncoder.encode(value, "UTF-8"));
                    delimiter = '&';
                }
            }
            link = (HttpsURLConnection) new URL(target.toString()).openConnection();
            link.setInstanceFollowRedirects(false);
            link.setConnectTimeout(10000);
            link.setReadTimeout(20000);
            link.setRequestMethod("POST");
            link.setRequestProperty("Accept", "application/json, text/plain, */*");
            link.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
            link.setRequestProperty("Origin", ORIGIN);
            link.setRequestProperty("Referer", ORIGIN + "/");
            link.setUseCaches(false);
            if (!token.isEmpty()) {
                link.setRequestProperty("Token", token);
            }
            int status = link.getResponseCode();
            try (InputStream input = status >= 400 ? link.getErrorStream() : link.getInputStream()) {
                String body = read(input);
                return checked(status, body, login);
            }
        } catch (SocketTimeoutException exception) {
            throw new Failure("连接移动教务超时，请稍后重试。", false, false);
        } catch (SSLException exception) {
            throw new Failure("无法建立安全的移动教务连接。", false, false);
        } catch (IOException exception) {
            throw new Failure("无法连接移动教务，请检查校园网或可用的校园 VPN。", false, false);
        } finally {
            if (link != null) {
                link.disconnect();
            }
        }
    }

    static JSONObject checked(int status, String body, boolean login) throws Failure {
        JSONObject response;
        try {
            response = new JSONObject(body);
        } catch (JSONException exception) {
            if (status == 401 || status == 403) {
                throw new Failure(login ? "移动教务拒绝了本次登录。" : "移动教务会话已失效。", !login, false);
            }
            throw new Failure("移动教务未返回可识别的结果（HTTP " + status + "）。", false, false);
        }
        int code = response.optInt("code", -1);
        String message = CampusData.value(response, "msg", "message");
        if (login && code != 1 && (message.contains("验证码") || message.toLowerCase(Locale.ROOT).contains("captcha"))) {
            JSONObject data = response.optJSONObject("data");
            String challenge = CampusData.value(data, "captchaData");
            String image = CampusData.value(data, "captchaImage", "imageBase64");
            if (challenge.isEmpty()) {
                challenge = CampusData.value(response, "captchaData");
            }
            if (image.isEmpty()) {
                image = CampusData.value(response, "captchaImage", "imageBase64");
            }
            throw new Failure("学校要求验证码，请完成学校提供的验证。", false, true, challenge, image);
        }
        boolean expired = !login && status >= 200 && status < 300 && code != 1 && EXPIRED_SESSION.matcher(message).find();
        if (status == 401 || status == 403 || code == 401 || code == 403 || expired) {
            throw new Failure(login ? "移动教务拒绝了本次登录。" : "移动教务会话已失效。", !login, false);
        }
        if (status < 200 || status >= 300 || code != 1) {
            String reason = login && status >= 200 && status < 300
                    ? "移动教务登录未成功，请确认账号和密码。"
                    : "移动教务未能完成此次查询（HTTP " + status + "）。";
            throw new Failure(reason, false, false);
        }
        return response;
    }

    private static String read(InputStream input) throws IOException {
        if (input == null) {
            return "";
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int length;
        while ((length = input.read(chunk)) != -1) {
            if (bytes.size() + length > MAX_BODY_BYTES) {
                throw new IOException("Response exceeds limit");
            }
            bytes.write(chunk, 0, length);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }
}
