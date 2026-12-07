"""Independent inspection of synthetic 1PUX export; run after StructuredMigrationTest.

Checks native documentAttributes and reference fields without using RosettaPass's reader.
Schema: https://support.1password.com/1pux-format/
Reference type: bitwarden/clients commit 51b9d34dd2ec973aa33ec74bdf8143edf4698fb2,
libs/importer/src/importers/onepassword/types/onepassword-1pux-importer-types.ts.
This checks the archive structure, not a signed-in 1Password restore.
"""
import json
from pathlib import Path
from zipfile import ZipFile


def main():
    with ZipFile(Path("app/build/compatibility/attachments.1pux")) as archive:
        assert all(".." not in name and not name.startswith("/") for name in archive.namelist())
        root = json.loads(archive.read("export.data"))
        records = root["accounts"][0]["vaults"][0]["items"]
        assert len(records) == 3
        parent, *documents = records
        assert parent["categoryUuid"] == "001"
        references = parent["details"]["sections"][0]["fields"]
        assert [field["value"]["reference"] for field in references] == [doc["uuid"] for doc in documents]
        for index, doc in enumerate(documents):
            assert doc["categoryUuid"] == "006"
            attributes = doc["details"]["documentAttributes"]
            assert attributes["fileName"] == "../same.bin"
            paths = [name for name in archive.namelist() if name.startswith("files/" + attributes["documentId"] + "___")]
            assert len(paths) == 1
            binary = archive.read(paths[0])
            assert binary == bytes([0, index + 1, 255])
            assert len(binary) == attributes["decryptedSize"]
    print("1PUX: two native documents, exact binary contents, parent references and safe archive paths verified")


if __name__ == "__main__":
    main()
