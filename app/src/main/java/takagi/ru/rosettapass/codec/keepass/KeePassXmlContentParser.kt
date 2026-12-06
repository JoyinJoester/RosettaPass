package takagi.ru.rosettapass.codec.keepass

import app.keemobile.kotpass.errors.FormatError
import app.keemobile.kotpass.models.DatabaseContent
import app.keemobile.kotpass.models.DeletedObject
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.Group
import app.keemobile.kotpass.models.Meta
import app.keemobile.kotpass.models.XmlContext
import app.keemobile.kotpass.xml.DefaultXmlContentParser
import app.keemobile.kotpass.xml.XmlContentParser
import org.redundent.kotlin.xml.Node
import org.redundent.kotlin.xml.TextElement
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.ext.DefaultHandler2
import java.io.InputStream
import javax.xml.parsers.SAXParserFactory

/** Whitespace-preserving & XXE/DTD-safe KDBX XML content parser reused from Monica. */
internal object KeePassXmlContentParser : XmlContentParser {
    override fun unmarshalContent(
        xmlData: ByteArray,
        contextBlock: (Meta) -> XmlContext.Decode,
    ): DatabaseContent = xmlData.inputStream().use { unmarshalContent(it, contextBlock) }

    override fun unmarshalContent(
        source: InputStream,
        contextBlock: (Meta) -> XmlContext.Decode,
    ): DatabaseContent {
        val handler = ContentHandler()
        val reader = SAXParserFactory.newInstance().newSAXParser().xmlReader
        reader.contentHandler = handler
        reader.errorHandler = handler
        reader.entityResolver = handler
        reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
        reader.parse(InputSource(source))
        val document = handler.root ?: throw FormatError.InvalidXml("No document found.")
        require(document.nodeName == "KeePassFile") { "Invalid KeePass XML document" }
        val meta = document.firstOrNull("Meta")?.let { KeePassKotpassXmlReader.readMeta(it) }
            ?: throw FormatError.InvalidXml("No metadata found.")
        val root = document.firstOrNull("Root") ?: throw FormatError.InvalidXml("No root found.")
        val group = root.firstOrNull("Group")?.let { node ->
            restoreGroupTags(KeePassKotpassXmlReader.readGroup(contextBlock(meta), node), node)
        } ?: throw FormatError.InvalidXml("No root group found.")
        val deletedNodes = root.firstOrNull("DeletedObjects")?.children?.filterIsInstance<Node>().orEmpty()
        val deleted: List<DeletedObject> = deletedNodes.filter { it.nodeName == "DeletedObject" }
            .mapNotNull { KeePassKotpassXmlReader.readDeletedObject(it) }
        return DatabaseContent(meta, group, deleted)
    }

    private fun Node.readTags(): List<String> = firstOrNull("Tags")?.children
        ?.filterIsInstance<TextElement>()?.joinToString("") { it.text }
        ?.split(',', ';')?.map(String::trim)?.filter(String::isNotEmpty)?.distinct().orEmpty()

    private fun restoreGroupTags(group: Group, node: Node): Group {
        val children = node.children.filterIsInstance<Node>()
        val groupNodes = children.filter { it.nodeName == "Group" }
        val entryNodes = children.filter { it.nodeName == "Entry" }
        return group.copy(
            tags = node.readTags(),
            groups = group.groups.zip(groupNodes) { child, xml -> restoreGroupTags(child, xml) },
            entries = group.entries.zip(entryNodes) { entry, xml -> restoreEntryTags(entry, xml) },
        )
    }

    private fun restoreEntryTags(entry: Entry, node: Node): Entry {
        val historyNodes = node.firstOrNull("History")?.children?.filterIsInstance<Node>()
            ?.filter { it.nodeName == "Entry" }.orEmpty()
        return entry.copy(
            tags = node.readTags(),
            history = entry.history.zip(historyNodes) { historic, xml -> restoreEntryTags(historic, xml) }
        )
    }

    override fun marshalContent(context: XmlContext.Encode, content: DatabaseContent, pretty: Boolean): String {
        val xml = DefaultXmlContentParser.marshalContent(context, content, pretty = true)
        val rootStart = xml.indexOf("<KeePassFile>")
        check(rootStart >= 0) { "KeePass XML writer did not produce its root element" }
        return xml.substring(0, rootStart) + xml.substring(rootStart).replace("\r", "&#13;")
    }

    private class ContentHandler : DefaultHandler2() {
        private data class Frame(val node: Node, val text: StringBuilder = StringBuilder())
        private val stack = ArrayDeque<Frame>()
        var root: Node? = null
            private set

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            val node = Node(qName)
            for (index in 0 until attributes.length) {
                node.attribute(attributes.getQName(index), attributes.getValue(index))
            }
            if (stack.isEmpty()) root = node else stack.last().node.addElement(node)
            stack.addLast(Frame(node))
        }

        override fun characters(chars: CharArray, start: Int, length: Int) {
            stack.lastOrNull()?.text?.append(chars, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val frame = stack.removeLast()
            if (frame.node.children.none { it is Node }) {
                if (frame.text.isNotEmpty() || frame.node.nodeName in setOf("Key", "Value")) {
                    frame.node.text(frame.text.toString())
                }
            }
        }

        override fun startDTD(name: String?, publicId: String?, systemId: String?) {
            throw SAXException("DTD is not permitted in KeePass XML")
        }

        override fun resolveEntity(publicId: String?, systemId: String?): InputSource {
            throw SAXException("External entities are not permitted in KeePass XML")
        }

        override fun error(error: SAXParseException) { throw error }
        override fun fatalError(error: SAXParseException) { throw error }
    }
}
