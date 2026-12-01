package pl.planlekcji.librus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalHtmlTest {

    private val loginPage = """
        <html><head>
          <meta charset="utf-8">
          <meta name="csrf-token" content="abc&amp;123">
        </head><body>
          <form class="search" method="get" action="/szukaj"><input name="q"></form>
          <form method="POST" action="/konto-librus/login/action" id="login-form">
            <input type="hidden" name="_token" value="tok">
            <input type='hidden' name='state' value='xyz'>
            <input type="email" name="email">
            <input type="password" name="password">
            <input data-name="nope" type="hidden" name="remember" value="">
          </form>
        </body></html>
    """.trimIndent()

    @Test
    fun `login form is parsed`() {
        val form = PortalHtml.parseLoginForm(loginPage)
        assertEquals("/konto-librus/login/action", form.action)
        assertEquals("abc&123", form.csrfToken)
        assertEquals(mapOf("_token" to "tok", "state" to "xyz", "remember" to ""), form.hiddenFields)
        assertTrue(PortalHtml.hasPasswordField(loginPage))
    }

    @Test
    fun `csrf falls back to hidden token`() {
        val form = PortalHtml.parseLoginForm("""<form method="post" action="login"><input type="hidden" name="_token" value="t1"></form>""")
        assertEquals("t1", form.csrfToken)
    }

    @Test
    fun `captcha on the login page itself is not an error`() {
        val page = loginPage + """<div class="g-recaptcha-response"></div>"""
        assertNull(PortalHtml.detectError(page, afterSubmit = false))
        assertEquals(LibrusErrorKind.CAPTCHA, PortalHtml.detectError(page, afterSubmit = true))
    }

    @Test
    fun `errors are recognised`() {
        assertEquals(
            LibrusErrorKind.WRONG_CREDENTIALS,
            PortalHtml.detectError("<div class=\"alert\">Nieprawidłowy login lub hasło</div>", afterSubmit = true),
        )
        assertEquals(LibrusErrorKind.SESSION_EXPIRED, PortalHtml.detectError("Sesja logowania wygasła", afterSubmit = true))
        assertEquals(LibrusErrorKind.MAINTENANCE, PortalHtml.detectError("Trwa przerwa techniczna", afterSubmit = false))
        assertNull(PortalHtml.detectError(loginPage, afterSubmit = true))
    }

    @Test
    fun `authorization code is extracted from app redirect`() {
        assertEquals("a/b c", PortalHtml.extractCode("app://librus?code=a%2Fb+c&state=1"))
        assertEquals("x", PortalHtml.extractCode("app://librus?state=1&code=x"))
        assertNull(PortalHtml.extractCode("app://librus?command=close"))
        assertNull(PortalHtml.extractCode("https://portal.librus.pl/?code=x"))
    }

    @Test
    fun `alert texts are cleaned for logs`() {
        val texts = PortalHtml.alertTexts("""<div class="alert alert-danger"><strong>Błąd:</strong>  zły   e-mail</div>""")
        assertEquals(listOf("Błąd: zły e-mail"), texts)
        assertFalse(PortalHtml.alertTexts(loginPage).isNotEmpty())
    }
}
