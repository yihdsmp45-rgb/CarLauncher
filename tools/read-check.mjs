// 자동 점검 QR 사진을 글로 되돌린다. 사용: node tools/read-check.mjs 사진1.heic 사진2.jpg ... > 결과.txt
// QR이 몇 개 빠져도 앞에서부터 이어진 데까지는 읽는다. 사진은 이 컴퓨터 안에서만 읽는다.
import { readFileSync, mkdtempSync, rmSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { constants, inflateSync, crc32 } from 'node:zlib';
import { prepareZXingModule, readBarcodes } from 'zxing-wasm/reader';

const wasm = readFileSync(createRequire(import.meta.url).resolve('zxing-wasm/reader/zxing_reader.wasm'));
prepareZXingModule({ overrides: { wasmBinary: wasm.buffer.slice(wasm.byteOffset, wasm.byteOffset + wasm.length) } });

const BASE45 = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:';
const temp = mkdtempSync(join(tmpdir(), 'check-'));

function image(path, i) {
  if (!/\.hei[cf]$/i.test(path)) return readFileSync(path);
  const jpg = join(temp, i + '.jpg');
  const script = `Add-Type -AssemblyName PresentationCore,WindowsBase
$in=[IO.File]::OpenRead($env:CHECK_IN); $out=[IO.File]::Create($env:CHECK_OUT)
$d=[Windows.Media.Imaging.BitmapDecoder]::Create($in,'PreservePixelFormat','OnLoad')
$e=New-Object Windows.Media.Imaging.JpegBitmapEncoder; $e.QualityLevel=95
$e.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($d.Frames[0])); $e.Save($out); $out.Close(); $in.Close()`;
  execFileSync('powershell.exe', ['-NoProfile', '-EncodedCommand', Buffer.from(script, 'utf16le').toString('base64')],
    { env: { ...process.env, CHECK_IN: resolve(path), CHECK_OUT: jpg }, stdio: ['ignore', 'ignore', 'inherit'] });
  return readFileSync(jpg);
}

const sets = new Map();
try {
  let i = 0;
  for (const path of process.argv.slice(2)) {
    const found = await readBarcodes(new Uint8Array(image(path, i++)), { formats: ['QRCode'], tryHarder: true, maxNumberOfSymbols: 20 });
    const ours = found.map(f => /^CL([0-9A-F]{4})(\d\d)(\d\d)(.*)$/s.exec(f.text)).filter(Boolean);
    console.error(`${path}: QR ${ours.length}개`);
    for (const [, id, n, total, body] of ours) {
      const key = id + total;
      if (!sets.has(key)) sets.set(key, { id, total: +total, parts: [] });
      sets.get(key).parts[+n - 1] = body;
    }
  }
} finally {
  rmSync(temp, { recursive: true, force: true });
}

if (sets.size === 0) { console.error('점검 QR을 찾지 못했습니다.'); process.exit(1); }
for (const { id, total, parts } of sets.values()) {
  const missing = Array.from({ length: total }, (_, n) => n).filter(n => parts[n] === undefined);
  if (missing.length) console.error(`빠진 QR: ${missing.map(n => n + 1).join(', ')} (모두 ${total}개)`);
  const bytes = [];
  for (const body of parts.slice(0, missing.length ? missing[0] : total)) for (let i = 0; i < body.length; i += 3) {
    const [a, b, c] = [0, 1, 2].map(k => BASE45.indexOf(body[i + k] ?? '0'));
    const v = a + b * 45 + c * 2025;
    if (i + 2 < body.length) bytes.push(v >> 8);
    bytes.push(v & 255);
  }
  if (bytes.length === 0) { console.error('첫 QR이 없어 읽을 수 없습니다.'); process.exitCode = 1; continue; }
  const text = inflateSync(Buffer.from(bytes), { finishFlush: constants.Z_SYNC_FLUSH });
  if (!missing.length && (crc32(text) & 0xffff).toString(16).toUpperCase().padStart(4, '0') !== id) {
    console.error('내용이 맞지 않습니다. 사진을 다시 읽어야 합니다.');
    process.exitCode = 1;
  }
  console.log(text.toString('utf8'));
}
