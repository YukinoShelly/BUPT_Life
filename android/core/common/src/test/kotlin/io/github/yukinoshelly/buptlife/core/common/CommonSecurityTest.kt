package io.github.yukinoshelly.buptlife.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommonSecurityTest {
    @Test
    fun redactorScrubsSecretsAndMasksTenDigitStudentIds() {
        val raw = "login user=2099000001 password=MySecret! Blade-Auth: eyJhbGci.payload.sig ticket=ST-12345 Cookie: JSESSIONID=abc"
        val clean = Redactor.scrub(raw)
        assertFalse(clean.contains("MySecret!"))
        assertFalse(clean.contains("eyJhbGci"))
        assertFalse(clean.contains("ST-12345"))
        assertFalse(clean.contains("JSESSIONID=abc"))
        assertFalse(clean.contains("2099000001"))
        assertTrue(clean.contains("2099****01"))
        assertEquals("2099****01", Redactor.maskStudentId("2099000001"))
    }

    @Test
    fun domainGuardPositiveAndNegativeAttachmentChecks() {
        // Positive
        assertTrue(DomainGuard.validateSchoolAttachmentUrl("https://apiucloud.bupt.edu.cn/file/a.pdf").isOk)
        assertTrue(DomainGuard.validateSchoolAttachmentUrl("https://oss.ucloud.bupt.edu.cn:443/x.zip").isOk)
        // Negative
        assertTrue(DomainGuard.validateSchoolAttachmentUrl("http://apiucloud.bupt.edu.cn/file/a.pdf").isErr)
        assertTrue(DomainGuard.validateSchoolAttachmentUrl("https://apiucloud.bupt.edu.cn.evil.com/a.pdf").isErr)
        assertTrue(DomainGuard.validateSchoolAttachmentUrl("https://user@apiucloud.bupt.edu.cn/a.pdf").isErr)
        assertTrue(DomainGuard.validateSchoolAttachmentUrl("https://apiucloud.bupt.edu.cn:8443/a.pdf").isErr)
    }

    @Test
    fun domainGuardBlocksSsrfPrivateRangesAndAllowsHttpsPublic() {
        assertTrue(DomainGuard.validateRemoteUploadSourceUrl("https://files.example.org/report.pdf").isOk)
        assertTrue(DomainGuard.validateRemoteUploadSourceUrl("https://127.0.0.1/secret").isErr)
        assertTrue(DomainGuard.validateRemoteUploadSourceUrl("https://169.254.169.254/latest/meta-data").isErr)
        assertTrue(DomainGuard.validateRemoteUploadSourceUrl("https://10.0.0.5/internal").isErr)
        assertTrue(DomainGuard.validateRemoteUploadSourceUrl("https://192.168.1.1/admin").isErr)
        assertTrue(DomainGuard.validateRemoteUploadSourceUrl("http://files.example.org/report.pdf").isErr)
    }

    @Test
    fun ocrDomainRequiresExplicitOptIn() {
        assertTrue(DomainGuard.validateCampusRequestUrl("https://ocr.byrdocs.org/ocr", allowOcr = false).isErr)
        assertTrue(DomainGuard.validateCampusRequestUrl("https://ocr.byrdocs.org/ocr", allowOcr = true).isOk)
    }
}
