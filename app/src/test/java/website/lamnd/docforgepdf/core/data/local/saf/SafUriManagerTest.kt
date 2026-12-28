package website.lamnd.docforgepdf.core.data.local.saf

import org.junit.Assert.assertEquals
import org.junit.Test

class SafUriManagerTest {

    @Test
    fun extractFallbackDisplayName_handlesPathsColonsAndBlanks() {
        assertEquals("report.pdf", SafUriManager.extractFallbackDisplayName("report.pdf"))
        assertEquals("report.pdf", SafUriManager.extractFallbackDisplayName("primary:Download/report.pdf"))
        assertEquals("doc.pdf", SafUriManager.extractFallbackDisplayName("primary:doc.pdf"))
        assertEquals("document.pdf", SafUriManager.extractFallbackDisplayName("primary:Download/"))
        assertEquals("document.pdf", SafUriManager.extractFallbackDisplayName(""))
        assertEquals("document.pdf", SafUriManager.extractFallbackDisplayName(null))
    }
}
