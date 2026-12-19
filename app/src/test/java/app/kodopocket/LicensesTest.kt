package app.kodopocket

import app.kodopocket.about.OpenSourceLicenses
import org.junit.Assert.assertEquals
import org.junit.Test

class LicensesTest {

    @Test
    fun `lines of a paragraph are joined and paragraphs stay`() {
        val text = """
                                 Apache License
                           Version 2.0, January 2004

      "License" shall mean the terms and conditions for use, reproduction,
      and distribution as defined by Sections 1 through 9 of this document.
   
   END OF TERMS AND CONDITIONS
        """
        assertEquals(
            "Apache License Version 2.0, January 2004\n\n" +
                "\"License\" shall mean the terms and conditions for use, reproduction, and distribution as defined by Sections 1 through 9 of this document.\n\n" +
                "END OF TERMS AND CONDITIONS",
            OpenSourceLicenses.reflow(text),
        )
    }

    @Test
    fun `windows line ends are paragraphs too`() {
        assertEquals("a b\n\nc", OpenSourceLicenses.reflow("a\r\nb\r\n\r\nc\r\n"))
    }
}
