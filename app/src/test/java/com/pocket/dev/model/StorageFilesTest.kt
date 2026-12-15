package com.pocket.dev.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StorageFilesTest {

    @Test
    fun documentsFilterMatchesSpecExtensions() {
        listOf("a.md", "a.txt", "a.doc", "a.docx", "a.pdf", "a.html").forEach {
            assertTrue("$it should be a document", StorageFileClassifier.isDocument(it))
        }
        listOf("a.png", "a.mp4", "a.zip", "noext").forEach {
            assertFalse("$it should not be a document", StorageFileClassifier.isDocument(it))
        }
    }

    @Test
    fun previewKindMapping() {
        assertEquals(StoragePreviewKind.IMAGE, StorageFileClassifier.previewKind("photo.JPG", null))
        assertEquals(StoragePreviewKind.VIDEO, StorageFileClassifier.previewKind("clip.mp4", null))
        assertEquals(StoragePreviewKind.AUDIO, StorageFileClassifier.previewKind("song.mp3", null))
        assertEquals(StoragePreviewKind.PDF, StorageFileClassifier.previewKind("paper.pdf", null))
        assertEquals(StoragePreviewKind.DOCX_TEXT, StorageFileClassifier.previewKind("letter.docx", null))
        assertEquals(StoragePreviewKind.HTML, StorageFileClassifier.previewKind("index.html", null))
        assertEquals(StoragePreviewKind.TEXT, StorageFileClassifier.previewKind("notes.md", null))
        assertEquals(StoragePreviewKind.TEXT, StorageFileClassifier.previewKind("data.json", null))
        assertEquals(StoragePreviewKind.EXTERNAL, StorageFileClassifier.previewKind("old.doc", null))
        assertEquals(StoragePreviewKind.UNSUPPORTED, StorageFileClassifier.previewKind("archive.zip", null))
        // MIME fallback when the extension is missing/unknown.
        assertEquals(StoragePreviewKind.IMAGE, StorageFileClassifier.previewKind("blob", "image/png"))
        assertEquals(StoragePreviewKind.PDF, StorageFileClassifier.previewKind("blob", "application/pdf"))
    }

    @Test
    fun mimeForKnownExtensions() {
        assertEquals("application/pdf", StorageFileClassifier.mimeFor("a.pdf"))
        assertEquals("video/mp4", StorageFileClassifier.mimeFor("a.mp4"))
        assertEquals("application/octet-stream", StorageFileClassifier.mimeFor("a.xyz"))
    }

    @Test
    fun docxXmlBecomesReadableText() {
        val xml = """
            <?xml version="1.0"?><w:document xmlns:w="x"><w:body>
            <w:p><w:r><w:t>Hello world</w:t></w:r></w:p>
            <w:p><w:r><w:t>Second &amp; line</w:t></w:r><w:r><w:tab/></w:r><w:r><w:t>tabbed</w:t></w:r></w:p>
            </w:body></w:document>
        """.trimIndent()
        val text = DocxTextExtractor.xmlToText(xml)
        assertEquals("Hello world\nSecond & line\ttabbed", text)
    }

    @Test
    fun docxExtractReadsDocumentXmlFromZip() {
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zipOut ->
                zipOut.putNextEntry(ZipEntry("word/document.xml"))
                zipOut.write("<w:document><w:p><w:r><w:t>Zip text</w:t></w:r></w:p></w:document>".toByteArray(Charsets.UTF_8))
                zipOut.closeEntry()
                zipOut.putNextEntry(ZipEntry("[Content_Types].xml"))
                zipOut.write("<Types/>".toByteArray(Charsets.UTF_8))
                zipOut.closeEntry()
            }
        }.toByteArray()
        assertEquals("Zip text", DocxTextExtractor.extract(zip))
    }

    @Test
    fun docxExtractReturnsNullForJunk() {
        assertNull(DocxTextExtractor.extract("not a zip".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun hyperframesFrontmatterParses() {
        val mdx = """
            ---
            title: "Aurora"
            description: "Night sky curtains."
            mode: "frame"
            ---

            Body here.
        """.trimIndent()
        val block = HyperframesCatalogParser.parseMdx("aurora.mdx", mdx)
        assertEquals("aurora", block?.id)
        assertEquals("Aurora", block?.title)
        assertEquals("Night sky curtains.", block?.description)
        assertEquals("aurora.html", block?.htmlFile)
    }

    @Test
    fun hyperframesHtmlExtraction() {
        val mdx = "before\n\n```html aurora.html\n<!doctype html><html><body>Hi</body></html>\n```\n\nafter"
        val html = HyperframesCatalogParser.extractHtml(mdx)
        assertTrue(html != null && html.contains("Hi"))
        assertNull(HyperframesCatalogParser.extractHtml("no code fence here"))
    }

    @Test
    fun formatSizeIsHumanReadable() {
        assertEquals("0 B", StorageFileClassifier.formatSize(0))
        assertEquals("512 B", StorageFileClassifier.formatSize(512))
        assertEquals("2 KB", StorageFileClassifier.formatSize(2048))
        assertEquals("1.5 MB", StorageFileClassifier.formatSize((1.5 * 1024 * 1024).toLong()))
    }
}
