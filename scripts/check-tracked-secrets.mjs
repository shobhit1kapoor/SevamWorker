import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';

export function findSecrets(content) {
  const findings = [];
  if (/\bsbp_[a-f0-9]{20,}\b/i.test(content)) findings.push('Supabase management token');
  if (/\bsb_secret_[A-Za-z0-9_-]{16,}/.test(content)) findings.push('Supabase secret key');
  if (/^\s*-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----\s*$/m.test(content)) findings.push('private key');
  for (const match of content.matchAll(/\beyJ[A-Za-z0-9_-]+\.([A-Za-z0-9_-]+)\.[A-Za-z0-9_-]+/g)) {
    try {
      if (JSON.parse(Buffer.from(match[1], 'base64url').toString()).role === 'service_role') {
        findings.push('Supabase service-role JWT');
        break;
      }
    } catch { /* Not a JWT payload. */ }
  }
  return findings;
}

export function forbiddenPath(path) {
  return /(^|\/)(local\.properties|\.env(?:\.supabase)?\.local|google-services\.json|firebase_app_id_file\.json)$|\.(jks|keystore|p12|pfx)$/i.test(path);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const paths = execFileSync('git', ['ls-files', '-z'], { maxBuffer: 32 * 1024 * 1024 })
    .toString().split('\0').filter(Boolean);
  let failed = false;
  for (const path of paths) {
    const issues = forbiddenPath(path) ? ['local secret artifact'] : [];
    let bytes;
    try { bytes = readFileSync(path); } catch { continue; }
    if (!bytes.includes(0)) issues.push(...findSecrets(bytes.toString('utf8')));
    if (issues.length) {
      console.error(`${path}: ${issues.join(', ')}`); // Never print credential values.
      failed = true;
    }
  }
  if (failed) process.exitCode = 1;
  else console.log('Tracked credential check passed.');
}
