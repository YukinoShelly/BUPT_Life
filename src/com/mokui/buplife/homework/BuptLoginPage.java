package com.mokui.buplife.homework;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BuptLoginPage {
    private static final String ORIGIN = "https://auth.bupt.edu.cn";
    private static final String LOGIN = ORIGIN + "/authserver/login?service=https%3A%2F%2Fucloud.bupt.edu.cn";
    private static final String DESKTOP_FORM = "/authserver/cas/login-normal.html";
    private static final String MOBILE_FORM = "/authserver/cas/login-mobile.html";
    private static final Pattern CHROME = Pattern.compile("Chrome/[0-9.]+");

    private BuptLoginPage() {
    }

    static String startUrl(boolean renew) {
        return renew ? LOGIN + "&renew=true" : LOGIN;
    }

    static String desktopUserAgent(String webViewAgent) {
        Matcher engine = CHROME.matcher(webViewAgent);
        if (!engine.find()) {
            return webViewAgent;
        }
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
                + engine.group() + " Safari/537.36";
    }

    static boolean isEntry(String url) {
        if (url == null) {
            return false;
        }
        try {
            URI uri = new URI(url);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "auth.bupt.edu.cn".equalsIgnoreCase(uri.getHost())
                    && uri.getRawUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                    && ("/authserver/login".equals(uri.getRawPath())
                    || DESKTOP_FORM.equals(uri.getRawPath()) || MOBILE_FORM.equals(uri.getRawPath()));
        } catch (URISyntaxException invalid) {
            return false;
        }
    }

    static String selectMode(boolean scan) {
        // The school wrapper supplies the form iframe for the current service login.
        return "(function(){"
                + "var origin='" + ORIGIN + "',desktop='" + DESKTOP_FORM + "',mobile='" + MOBILE_FORM + "';"
                + "if(location.origin!==origin||(location.pathname!=='/authserver/login'"
                + "&&location.pathname!==desktop&&location.pathname!==mobile))return false;"
                + "var label='" + (scan ? "扫码登录" : "密码登录") + "';"
                + "function select(doc){"
                + "var nodes=doc.querySelectorAll('button,a,li,label,[role=tab],[role=button],span,div');"
                + "for(var i=nodes.length-1;i>=0;--i){var tab=nodes[i];"
                + "if(tab.getClientRects().length&&tab.textContent.replace(/\\s/g,'')===label){"
                + "if(tab.getAttribute('aria-selected')!=='true')tab.click();return true;}}return false;}"
                + "var frame=document.getElementById('loginIframe');"
                + "if(frame && frame.contentDocument){try{"
                + "var page=new URL(frame.contentWindow.location.href);"
                + "if(page.origin===origin && (page.pathname===desktop||page.pathname===mobile)"
                + "&&select(frame.contentDocument))return true;"
                + "}catch(unavailable){}}"
                + "return select(document);})()";
    }
}
