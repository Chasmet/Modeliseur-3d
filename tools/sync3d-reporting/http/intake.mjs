/** Sync3D isolated HTTP adapter candidate. Not installed or deployed.
 * Mount BEFORE generic body parsers. Require a dedicated least-privilege
 * autocommit SQL pool and an explicitly configured verified-peer resolver.
 */
import { createHmac } from 'node:crypto';
import { isIP } from 'node:net';

const PATH = '/v1/sync3d/reports';
const MAX_BODY = 4096;
const KEYS = ['report_id', 'category', 'surface', 'comment', 'app_version'];
const CATEGORIES = new Set(['child_safety','sexual_content','violence','deception','hate','other']);
const SURFACES = new Set(['photo','fusion','relief','profiles','retouch','other']);
const UUID4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const QUERY = 'SELECT sync3d_reporting.accept_report($1::uuid,$2::text,$3::text,$4::text,$5::text,$6::text) AS result';
const decoder = new TextDecoder('utf-8', { fatal: true });

/** Parse an object of strings only; reject duplicate keys, trailing bytes,
 * nested values, unpaired surrogate values, and other ambiguous input. */
export function parseReport(buffer) {
  if (!Buffer.isBuffer(buffer) || buffer.length < 1 || buffer.length > MAX_BODY) throw new Error('size');
  const text = decoder.decode(buffer);
  let i = 0;
  const skip = () => { while (i < text.length && /[ \t\r\n]/.test(text[i])) i++; };
  const consume = char => { skip(); if (text[i++] !== char) throw new Error('syntax'); };
  const readString = () => {
    skip();
    if (text[i] !== '"') throw new Error('string');
    const start = i++;
    let closed = false;
    while (i < text.length) {
      const c = text[i++];
      if (c === '"') { closed = true; break; }
      if (c === '\\') { if (i === text.length) throw new Error('escape'); i++; }
      else if (c.charCodeAt(0) < 32) throw new Error('control');
    }
    if (!closed) throw new Error('string');
    const s = JSON.parse(text.slice(start, i));
    if (/[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/u.test(s)) throw new Error('unicode');
    return s;
  };
  const obj = Object.create(null);
  consume('{');
  skip();
  if (text[i] === '}') throw new Error('empty');
  while (true) {
    const key = readString();
    if (!KEYS.includes(key) || Object.hasOwn(obj,key)) throw new Error('field');
    consume(':');
    obj[key] = readString();
    skip();
    if (text[i] === '}') { i++; break; }
    consume(',');
  }
  skip();
  if (i !== text.length || Object.keys(obj).length !== KEYS.length) throw new Error('fields');
  if (!UUID4.test(obj.report_id) || !CATEGORIES.has(obj.category) || !SURFACES.has(obj.surface) ||
      [...obj.comment].length > 500 || /[\u0000-\u0008\u000b-\u001f]/.test(obj.comment) ||
      !/^[0-9.]{1,24}$/.test(obj.app_version)) throw new Error('value');
  return obj;
}

export function normalizePeer(peer) {
  if (typeof peer !== 'string' || peer.includes('%')) throw new Error('peer');
  const af = isIP(peer);
  if (af === 4) return peer;
  if (af !== 6) throw new Error('peer');
  const canon = new URL('http://[' + peer + ']/').hostname.slice(1,-1).toLowerCase();
  const match = /^::ffff:([0-9a-f]{1,4}):([0-9a-f]{1,4})$/.exec(canon);
  if (match) {
    const a=Number.parseInt(match[1],16), b=Number.parseInt(match[2],16);
    return [a>>8,a&255,b>>8,b&255].join('.');
  }
  return canon;
}

/** For direct TLS/socket deployment only; NOT a verified proxy chain resolver.
 * Never use user-supplied forwarding headers to derive the quota bucket.
 */
export const directPeer = req => req.socket?.remoteAddress;

function reply(res, status, body) {
  const payload = JSON.stringify(body);
  res.writeHead(status, {'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store',
    'Content-Length': Buffer.byteLength(payload), 'Connection':'close'});
  res.end(payload);
}
function headerCount(req,name) {
  let n=0;
  for(let i=0;i<req.rawHeaders.length;i+=2) if(req.rawHeaders[i].toLowerCase()===name) n++;
  return n;
}
async function boundedBody(req, length) {
  const chunks=[]; let seen=0;
  for await (const chunk of req) {
    seen+=chunk.length;
    if (seen>length || seen>MAX_BODY) throw new Error('size');
    chunks.push(chunk);
  }
  if(seen!==length) throw new Error('incomplete');
  return Buffer.concat(chunks,seen);
}

/** pool.query must be a dedicated pg.Pool autocommit query, not a transaction
 * client: a returned 201 is valid only after the commit is acknowledged.
 * In production set query/statement/idle transaction timeouts on the pool/role.
 * verifiedPeer is explicitly injected; do not use Express trust proxy generically.
 */
export function createIntake({ pool, rateSecret, verifiedPeer, now = Date.now }) {
  if (!pool || typeof pool.query !== 'function' || !Buffer.isBuffer(rateSecret) ||
      rateSecret.length < 32 || typeof verifiedPeer !== 'function' || typeof now !== 'function')
    throw new Error('isolated intake not configured');
  const key=Buffer.from(rateSecret);
  return async function sync3dIntake(req,res,next) {
    if(req.url!==PATH) {
      if(req.url?.startsWith(PATH+'?')) return reply(res,404,{error:'not_found'});
      if(typeof next==='function') return next();
      return reply(res,404,{error:'not_found'});
    }
    if(req.method!=='POST') return reply(res,404,{error:'not_found'});
    let peer;
    try { peer=normalizePeer(await verifiedPeer(req)); }
    catch { return reply(res,403,{error:'untrusted_proxy'}); }
    // Mount before any body parser; never accept an already-parsed body.
    if(req.body!==undefined || req.readableEnded) return reply(res,503,{error:'temporarily_unavailable'});
    if (headerCount(req,'content-type')!==1 ||
      !/^application\/json(?:\s*;\s*charset\s*=\s*(?:"utf-8"|utf-8))?$/i.test(req.headers['content-type']||'') ||
      headerCount(req,'transfer-encoding')!==0 || headerCount(req,'content-encoding')!==0)
      return reply(res,415,{error:'unsupported_content_type'});
    const rawLength=req.headers['content-length'];
    if(headerCount(req,'content-length')!==1 || !/^[0-9]+$/.test(rawLength||''))
      return reply(res,411,{error:'length_required'});
    const length=Number(rawLength);
    if(!Number.isSafeInteger(length)||length<1||length>MAX_BODY) return reply(res,413,{error:'invalid_size'});
    const bodyDeadline=setTimeout(()=>req.destroy(),8000);
    bodyDeadline.unref();
    let report;
    try { report=parseReport(await boundedBody(req,length)); }
    catch { if(!res.destroyed&&!res.writableEnded)reply(res,400,{error:'invalid_report'}); return; }
    finally { clearTimeout(bodyDeadline); }
    const millis=now();
    if(!Number.isFinite(millis)) return reply(res,503,{error:'temporarily_unavailable'});
    const bucket=createHmac('sha256',key).update(String(Math.floor(millis/86400000))+':'+peer).digest('hex');
    let status;
    try {
      const result=await pool.query({text:QUERY,values:[report.report_id,report.category,report.surface,report.comment,report.app_version,bucket]});
      status=result?.rows?.length===1?result.rows[0].result:undefined;
    } catch { return reply(res,503,{error:'temporarily_unavailable'}); }
    if(status===200||status===201) return reply(res,status,{report_id:report.report_id,status:'received'});
    const errors={400:'invalid_report',409:'id_conflict',429:'rate_limited'};
    if(Object.hasOwn(errors,status)) return reply(res,status,{error:errors[status]});
    return reply(res,503,{error:'temporarily_unavailable'});
  };
}
