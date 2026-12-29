// NEMESIS가 받는 zip(윈도우 방식 표시, 권한 비트 없음)을 만든다. node zip.mjs <폴더> <zip>
import fs from 'node:fs'; import path from 'node:path'; import zlib from 'node:zlib';
const [src, out] = process.argv.slice(2);
const files = fs.readdirSync(src, {recursive: true}).map(f => f.replaceAll('\\', '/')).filter(f => fs.statSync(path.join(src, f)).isFile()).sort();
const parts = [], dir = []; let at = 0;
const date = ((2026 - 1980) << 9) | (12 << 5) | 29;
for (const f of files) {
  if (!/^[\x20-\x7e]+$/.test(f)) throw Error('영문 이름만: ' + f);
  const raw = fs.readFileSync(path.join(src, f)), zip = zlib.deflateRawSync(raw, {level: 9}), name = Buffer.from(f);
  const h = Buffer.alloc(26);
  h.writeUInt16LE(20, 0); h.writeUInt16LE(0, 2); h.writeUInt16LE(8, 4); h.writeUInt16LE(0, 6); h.writeUInt16LE(date, 8);
  h.writeUInt32LE(zlib.crc32(raw), 10); h.writeUInt32LE(zip.length, 14); h.writeUInt32LE(raw.length, 18); h.writeUInt16LE(name.length, 22);
  parts.push(Buffer.from('PK\x03\x04', 'latin1'), h, name, zip);
  const c = Buffer.alloc(14); c.writeUInt32LE(at, 10);
  dir.push(Buffer.from('PK\x01\x02\x14\x00', 'latin1'), h, c, name);
  at += 30 + name.length + zip.length;
}
const cd = Buffer.concat(dir), end = Buffer.alloc(18);
end.writeUInt16LE(files.length, 4); end.writeUInt16LE(files.length, 6); end.writeUInt32LE(cd.length, 8); end.writeUInt32LE(at, 12);
fs.writeFileSync(out, Buffer.concat([...parts, cd, Buffer.from('PK\x05\x06', 'latin1'), end]));
