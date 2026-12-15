import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer, request } from 'node:http';
import { createHmac } from 'node:crypto';
import { createIntake, directPeer, normalizePeer, parseReport } from './intake.mjs';
const rp={report_id:'12345678-1234-4234-8234-123456789abc',category:'other',surface:'photo',comment:'fixture 😀',app_version:'6.19.0'};
const good=Buffer.from(JSON.stringify(rp));
const key=Buffer.alloc(32,7), millis=123456789;
const path='/v1/sync3d/reports';
function req(server,{url=path,method='POST',data=good,headers={}}={}) {
  return new Promise((resolve,reject)=>{
    const opts={host:'127.0.0.1',port:server.address().port,path:url,method,headers:{'Content-Type':'application/json','Content-Length':data.length,...headers}};
    const r=request(opts,res=>{let b='';res.setEncoding('utf8');res.on('data',x=>b+=x);res.on('end',()=>resolve({status:res.statusCode,headers:res.headers,body:JSON.parse(b)}))});
    r.on('error',reject);r.end(data)
  });
}
async function withServer(fn,execute,verifiedPeer=directPeer){
  const middleware=createIntake({pool:{query:execute},rateSecret:key,verifiedPeer,now:()=>millis});
  const server=createServer((q,s)=>middleware(q,s,()=>{s.writeHead(200,{'Content-Type':'application/json'});s.end('{"other":"untouched"}')}));
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  try {return await fn(server)} finally {await new Promise(resolve=>server.close(resolve))}
}
test('strict flat report and duplicate fields, UTF-8 / UUID / limits',()=>{
  assert.equal(parseReport(good).comment,rp.comment);
  const variants=[
    good.toString().replace('"category":"other"','"category":"other","category":"other"'),
    good.toString().replace('"comment":"fixture 😀"','"comment":{}'),
    good.toString().replace('"comment":"fixture 😀"','"comment":"\\ud800"'),
    JSON.stringify({...rp,comment:'x'.repeat(501)}),
    JSON.stringify({...rp,purchase_token:'reject'}),
    JSON.stringify({...rp,report_id:'12345678-1234-1234-8234-123456789abc'}),
    good.toString()+'x'
  ];
  for(const sample of variants) assert.throws(()=>parseReport(Buffer.from(sample)),sample.slice(0,100));
  assert.throws(()=>parseReport(Buffer.from([0xff])));
});
test('IP normalization and proxy input',()=>{
  assert.equal(normalizePeer('::ffff:127.0.0.1'),'127.0.0.1');
  assert.equal(normalizePeer('0:0:0:0:0:ffff:7f00:1'),'127.0.0.1');
  assert.equal(normalizePeer('2001:0db8:0:0:0:0:0:1'),'2001:db8::1');
  assert.throws(()=>normalizePeer('fe80::1%eth0'));
  assert.throws(()=>normalizePeer('127.0.0.1, 203.0.113.1'));
});
test('real HTTP request maps to one parameterized SQL query, ignores forged forwarding data',async()=>{
  let count=0;
  await withServer(async s=>{
    const response=await req(s,{headers:{'X-Forwarded-For':'203.0.113.99','X-Sync3D-Client-IP':'203.0.113.10'}});
    assert.equal(response.status,201);assert.deepEqual(response.body,{report_id:rp.report_id,status:'received'});
    assert.equal(response.headers['cache-control'],'no-store');
    assert.equal(count,1);
  },async q=>{
    count++;
    assert.match(q.text,/\$1::uuid,\$2::text,\$3::text,\$4::text,\$5::text,\$6::text/);
    const bucket=createHmac('sha256',key).update('1:127.0.0.1').digest('hex');
    assert.deepEqual(q.values,[rp.report_id,rp.category,rp.surface,rp.comment,rp.app_version,bucket]);
    return {rows:[{result:201}]}
  });
});
test('invalid request rejected before SQL; other routes untouched',async()=>{
  await withServer(async s=>{
    assert.equal((await req(s,{headers:{'Content-Type':'text/plain'}})).status,415);
    assert.equal((await req(s,{data:Buffer.alloc(4097,0x20)})).status,413);
    assert.equal((await req(s,{data:Buffer.from('{}')})).status,400);
    assert.equal((await req(s,{url:path+'?id=one'})).status,404);
    assert.equal((await req(s,{method:'GET',data:Buffer.alloc(0)})).status,404);
    assert.deepEqual((await req(s,{url:'/other'})).body,{other:'untouched'});
  },async()=>{assert.fail('unexpected SQL')});
});
test('status contract and database failures never claim a receipt',async()=>{
  let statuses=[200,409,429,400,123,Error('private database details')];
  await withServer(async s=>{
    for(const status of [200,409,429,400,503,503]){
      let resp=await req(s);assert.equal(resp.status,status);
      if(status!==200)assert.equal(resp.body.report_id,undefined);
      assert.equal(JSON.stringify(resp.body).includes('private database'),false);
    }
  },async()=>{const v=statuses.shift();if(v instanceof Error)throw v;return {rows:[{result:v}]}});
});
test('unverified proxy rejects before SQL',async()=>{
  await withServer(async s=>{assert.equal((await req(s)).status,403)},async()=>{assert.fail('unexpected SQL')},()=>{throw new Error('unverified')});
});
