// For tests/link_check.py: makes a Safe Keeping-style key pair, and opens what the page sealed with it (the same
// algorithm as Safe Keeping's L.dropOpen: ECDH P-256, HKDF-SHA256 "safe-keeping-drop-v1", AES-256-GCM with AAD key:id).
// Usage: node sk_seal_helper.js keys   |   node sk_seal_helper.js open <privJwk> <itemJson> <ctB64...file>
const {subtle} = globalThis.crypto, EC = {name: "ECDH", namedCurve: "P-256"}, enc8 = t => new TextEncoder().encode(t);
const b64d = t => Uint8Array.from(Buffer.from(t, "base64"));
(async () => {
  const [cmd, a, b, c] = process.argv.slice(2);
  if (cmd === "keys") {
    const k = await subtle.generateKey(EC, true, ["deriveBits"]);
    process.stdout.write(JSON.stringify({id: require("crypto").randomBytes(12).toString("hex"), pub: await subtle.exportKey("jwk", k.publicKey), priv: await subtle.exportKey("jwk", k.privateKey)}));
    return;
  }
  const priv = await subtle.importKey("jwk", JSON.parse(a), EC, false, ["deriveBits"]), item = JSON.parse(b);
  const ct = Buffer.concat(JSON.parse(require("fs").readFileSync(c, "utf8")).map(p => Buffer.from(p, "base64")));
  const eph = await subtle.importKey("jwk", item.eph, EC, false, []);
  const bits = await subtle.deriveBits({name: "ECDH", public: eph}, priv, 256);
  const hk = await subtle.importKey("raw", bits, "HKDF", false, ["deriveKey"]);
  const key = await subtle.deriveKey({name: "HKDF", hash: "SHA-256", salt: b64d(item.salt), info: enc8("safe-keeping-drop-v1")}, hk, {name: "AES-GCM", length: 256}, false, ["decrypt"]);
  const aad = x => enc8(item.key + ":" + item.id + x);
  const meta = JSON.parse(new TextDecoder().decode(await subtle.decrypt({name: "AES-GCM", iv: b64d(item.miv), additionalData: aad(":meta")}, key, b64d(item.meta))));
  const bytes = new Uint8Array(await subtle.decrypt({name: "AES-GCM", iv: b64d(item.iv), additionalData: aad("")}, key, ct));
  const sha = require("crypto").createHash("sha256").update(bytes).digest("hex");
  process.stdout.write(JSON.stringify({meta, size: bytes.length, sha}));
})().catch(e => { process.stdout.write(JSON.stringify({error: String(e)})); });
