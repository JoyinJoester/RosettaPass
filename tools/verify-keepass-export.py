"""Independent PyKeePass checks for the synthetic structured KDBX fixture."""
from pykeepass import PyKeePass


def main():
    vault = PyKeePass("app/build/compatibility/structured.kdbx", password="test-only-master")
    assert len(vault.entries) == 1
    entry = vault.entries[0]
    assert entry.title == "current"
    assert entry.tags == ["work", "中文"]
    assert len(entry.attachments) == 1
    attachment = entry.attachments[0]
    assert attachment.filename == "../not-extracted.bin"
    assert attachment.data == bytes([0, 1, 255, 2])
    assert len(entry.history) == 1
    previous = entry.history[0]
    assert previous.title == "old"
    assert previous.uuid == entry.uuid
    assert int(previous.mtime.timestamp()) == 1700000100
    print("PyKeePass: attachment bytes, tags, history title, UUID and modification time verified")


if __name__ == "__main__":
    main()
