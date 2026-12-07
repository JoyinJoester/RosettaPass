// Run after InteropCorpusTest. Requires the pinned official @bitwarden/cli 2026.11.1
// package and its dependencies under build/compat-sources/package (npm install --ignore-scripts).
// Only the CLI entry call is replaced to expose its bundled importers. Parsing code is unchanged.
// This verifies official importer output in memory, not an authenticated account restore.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const assert = require('node:assert/strict');
const root = process.cwd();
const packageRoot = path.join(root, 'build/compat-sources/package');
const bundlePath = path.join(packageRoot, 'build/bw.js');
const bundle = fs.readFileSync(bundlePath, 'utf8');
assert.equal(crypto.createHash('sha256').update(bundle).digest('hex'), '5fdd56c7497a68ef3ec782f709df6409eae9167e5babdd65747cf02e394068d3');
const names = ['BitwardenJsonImporter', 'BitwardenCsvImporter', 'LastPassCsvImporter', 'NordPassCsvImporter',
    'DashlaneCsvImporter', 'ProtonPassJsonImporter', 'ChromeCsvImporter', 'FirefoxCsvImporter', 'SafariCsvImporter',
    'KeePassXCsvImporter', 'OnePasswordWinCsvImporter', 'OnePassword1PuxImporter',
    'BitwardenPasswordProtectedImporter', 'DefaultKeyGenerationService', 'EncryptServiceImplementation',
    'NodeCryptoFunctionService', 'CliSdkLoadService'];
const marker = '\nmain();\n';
assert.equal(bundle.split(marker).length, 2);
const exposed = path.join(packageRoot, 'build/interop.cjs');
fs.writeFileSync(exposed, bundle.replace(marker, '\nmodule.exports = {' + names.join(',') + '};\n'));
const parsers = require(exposed);
const conf = { getFeatureFlag: async () => false };
const cases = {
    BITWARDEN_JSON: ['BitwardenJsonImporter'], BITWARDEN_CSV: ['BitwardenCsvImporter'],
    CHROME_CSV: ['ChromeCsvImporter'], VIA_CSV: ['ChromeCsvImporter'], FIREFOX_CSV: ['FirefoxCsvImporter'],
    SAFARI_CSV: ['SafariCsvImporter'], KEEPASS_CSV: ['KeePassXCsvImporter'], LASTPASS_CSV: ['LastPassCsvImporter', conf],
    NORDPASS_CSV: ['NordPassCsvImporter'], DASHLANE_CSV: ['DashlaneCsvImporter', conf], ONEPASSWORD_1PUX: ['OnePassword1PuxImporter', conf],
};
const password = '  synthetic,"secret"\r\nline2  ';
const corpus = path.join(root, 'app/build/compatibility');
(async () => {
    const evidence = [];
    for (const [format, [name, ...args]] of Object.entries(cases)) {
        const filename = fs.readdirSync(corpus).find(x => x.startsWith(format + '.'));
        let data = fs.readFileSync(path.join(corpus, filename));
        if (format === 'ONEPASSWORD_1PUX') {
            const zip = await require(path.join(packageRoot, 'node_modules/jszip')).loadAsync(data);
            data = await zip.file('export.data').async('string');
        } else data = data.toString('utf8');
        const result = await new parsers[name](...args).parse(data);
        assert(result.success, format + ': importer rejected file');
        const login = result.ciphers.find(x => x.type === 1 && x.login.username === ' user ');
        const simple = result.ciphers.find(x => x.type === 1 && x.login.username === 'second');
        assert(login && simple, format + ': login missing');
        assert.equal(simple.login.password, ' plain-secret ', format + ': ordinary password changed');
        const exact = format === 'BITWARDEN_JSON' || format === 'ONEPASSWORD_1PUX';
        assert.equal(login.login.password, exact ? password : password.replace(/\r\n/g, '\n'), format + ': unexpected credential change');
        const record = { format, importer: name, count: result.ciphers.length,
            exactPassword: exact, limitation: exact ? null : 'Official CSV importer normalizes CRLF to LF inside passwords' };
        evidence.push(record);
        console.log(`${format}: accepted ${record.count}; ${exact ? 'exact credentials' : 'CRLF password change confirmed; warning required'}`);
    }
    await new parsers.CliSdkLoadService().loadAndInit();
    const cryptoFunctions = new parsers.NodeCryptoFunctionService();
    const logger = { warning() {}, error() {} };
    const encryptedImporter = new parsers.BitwardenPasswordProtectedImporter(null,
        new parsers.EncryptServiceImplementation(cryptoFunctions, logger, true), { t: key => key }, null,
        new parsers.DefaultKeyGenerationService(cryptoFunctions), null, async () => 'test-master-password');
    const encryptedResult = await encryptedImporter.parse(fs.readFileSync(path.join(corpus, 'BITWARDEN_JSON_ENCRYPTED.json'), 'utf8'));
    assert(encryptedResult.success, 'Official encrypted importer rejected export');
    assert.equal(encryptedResult.ciphers.find(x => x.login?.username === ' user ').login.password, password);
    evidence.push({ format: 'BITWARDEN_JSON_ENCRYPTED', importer: 'BitwardenPasswordProtectedImporter', count: encryptedResult.ciphers.length, exactPassword: true });
    console.log('BITWARDEN_JSON_ENCRYPTED: official KDF, decryption and importer passed; exact credentials');
    // Independent native input is accepted both by RosettaPass's JVM/device tests and this official parser.
    const proton = await new parsers.ProtonPassJsonImporter({ t: key => key }, conf, logger).parse(
        fs.readFileSync(path.join(root, 'app/src/test/resources/native/proton.json'), 'utf8'));
    assert(proton.success, 'Proton native schema rejected');
    assert.equal(proton.ciphers.length, 1);
    assert.equal(proton.ciphers[0].login.password, password);
    assert.equal(proton.ciphers[0].login.username, ' user ');
    evidence.push({ format: 'PROTON_PASS_JSON', importer: 'ProtonPassJsonImporter', direction: 'shared native input fixture', count: 1, exactPassword: true });
    console.log('PROTON_PASS_JSON: independent native fixture accepted; exact credentials');
    const structured = await new parsers.BitwardenJsonImporter().parse(
        fs.readFileSync(path.join(corpus, 'structured-bitwarden.json'), 'utf8'));
    assert(structured.success, 'Native identity/SSH export rejected');
    assert.equal(structured.ciphers.length, 2);
    const identity = structured.ciphers.find(x => x.type === 4);
    const ssh = structured.ciphers.find(x => x.type === 5);
    assert(identity && ssh, 'Native identity or SSH type missing');
    assert.equal(identity.identity.firstName, ' sample ');
    assert.equal(identity.identity.passportNumber, ' TEST ');
    assert.equal(ssh.sshKey.privateKey, ' key\n');
    assert.equal(ssh.sshKey.publicKey, 'pub');
    assert.equal(ssh.sshKey.keyFingerprint, 'fp');
    evidence.push({ format: 'BITWARDEN_STRUCTURED', importer: 'BitwardenJsonImporter', count: 2, exactFields: true });
    console.log('BITWARDEN_STRUCTURED: native identity and SSH fields accepted unchanged');
    fs.writeFileSync(path.join(root, 'build/official-importers-results.json'), JSON.stringify({ version: '2026.11.1', evidence }, null, 2));
})().catch(error => { console.error(error.message); process.exitCode = 1; });
