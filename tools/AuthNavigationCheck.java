package com.mokui.buplife.homework;

public final class AuthNavigationCheck {
    public static void main(String[] args) {
        if (args.length == 1) {
            if ("qr-layout".equals(args[0]) || "qr-full-page".equals(args[0])) {
                System.out.print(BuptQrLayout.script("qr-layout".equals(args[0])));
            } else {
                System.out.print(BuptLoginPage.selectMode("scan".equals(args[0])));
            }
            return;
        }
        require(HomeworkFlow.isSchoolUrl("https://auth.bupt.edu.cn/authserver/login"));
        require(HomeworkFlow.isSchoolUrl("https://sso.bupt.edu.cn/verify"));
        require(!HomeworkFlow.isSchoolUrl("http://auth.bupt.edu.cn/authserver/login"));
        require(!HomeworkFlow.isSchoolUrl("https://auth.bupt.edu.cn.example.test/"));
        require(!HomeworkFlow.isSchoolUrl("https://fakebupt.edu.cn/"));
        require(!HomeworkFlow.isSchoolUrl("https://example.test@auth.bupt.edu.cn/"));
        require(!HomeworkFlow.isSchoolUrl("https://auth.bupt.edu.cn:8443/"));
        require(!HomeworkFlow.isSchoolUrl("file:///local.html"));

        String ticket = "ST-001-Ab_~.z";
        require(ticket.equals(HomeworkFlow.callbackTicket("https://ucloud.bupt.edu.cn?ticket=" + ticket)));
        require(ticket.equals(HomeworkFlow.callbackTicket("https://UCLOUD.BUPT.EDU.CN:443/?ticket=" + ticket)));
        require(HomeworkFlow.callbackTicket("https://auth.bupt.edu.cn/?ticket=" + ticket) == null);
        require(HomeworkFlow.callbackTicket("https://ucloud.bupt.edu.cn/work?ticket=" + ticket) == null);
        require(HomeworkFlow.callbackTicket("https://ucloud.bupt.edu.cn/#?ticket=" + ticket) == null);
        require(HomeworkFlow.callbackTicket("https://ucloud.bupt.edu.cn/?ticket=PT-example") == null);
        require(HomeworkFlow.callbackTicket("https://ucloud.bupt.edu.cn/?ticket=ST-1&ticket=ST-2") == null);
        require(HomeworkFlow.callbackTicket("https://ucloud.bupt.edu.cn/?ticket=ST-%20") == null);
        require(BuptLoginPage.startUrl(false).endsWith("?service=https%3A%2F%2Fucloud.bupt.edu.cn"));
        require(BuptLoginPage.startUrl(true).endsWith("&renew=true"));
        require(BuptLoginPage.isEntry(BuptLoginPage.startUrl(false)));
        require(BuptLoginPage.isEntry("https://auth.bupt.edu.cn:443/authserver/cas/login-normal.html"));
        require(BuptLoginPage.isEntry("https://auth.bupt.edu.cn/authserver/cas/login-mobile.html"));
        require(!BuptLoginPage.isEntry("https://app.bupt.edu.cn/authserver/login"));
        require(!BuptLoginPage.isEntry("https://auth.bupt.edu.cn/authserver/clientredirect?client_name=mc-qr"));
        require(!BuptLoginPage.isEntry("http://auth.bupt.edu.cn/authserver/login"));
        String ua = "Mozilla/5.0 (Linux; Android 14; wv) AppleWebKit/537.36 Chrome/138.0.0.0 Mobile Safari/537.36";
        String desktop = BuptLoginPage.desktopUserAgent(ua);
        require(desktop.contains("Chrome/138.0.0.0") && !desktop.contains("Android") && !desktop.contains("Mobile"));
        System.out.println("CAS navigation checks passed");
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new AssertionError();
        }
    }
}
