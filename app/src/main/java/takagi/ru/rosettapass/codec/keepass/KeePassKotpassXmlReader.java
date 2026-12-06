package takagi.ru.rosettapass.codec.keepass;

import app.keemobile.kotpass.models.DeletedObject;
import app.keemobile.kotpass.models.Group;
import app.keemobile.kotpass.models.Meta;
import app.keemobile.kotpass.models.XmlContext;
import app.keemobile.kotpass.xml.DeletedObjectKt;
import app.keemobile.kotpass.xml.GroupKt;
import app.keemobile.kotpass.xml.MetaKt;
import org.redundent.kotlin.xml.Node;

final class KeePassKotpassXmlReader {
    private KeePassKotpassXmlReader() {}

    static Meta readMeta(Node node) {
        return MetaKt.unmarshalMeta(node);
    }

    static Group readGroup(XmlContext.Decode context, Node node) {
        return GroupKt.unmarshalGroup(context, node);
    }

    static DeletedObject readDeletedObject(Node node) {
        return DeletedObjectKt.unmarshalDeletedObject(node);
    }
}
