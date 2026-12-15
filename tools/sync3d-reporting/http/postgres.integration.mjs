/** Real HTTP + PostgreSQL test, disposable CI database ONLY. */
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { createServer } from 'node:http';
import { randomUUID } from 'node:crypto';
import { createIntake, directPeer } from './intake.mjs';
if(process.env.PGDATABASE!=='sync3d_fixture'||process.env.PGHOST!=='127.0.0.1'||
   !process.env.SYNC3D_PG_MODULE||process.env.SYNC3D_FIXTURE_ONLY!=='1')throw Error('refuse non-fixture database');
const require=createRequire(import.meta.url);
const {Pool}=require(process.env.SYNC3D_PG_MODULE);
const pool=new Pool({host:'127.0.0.1',port:Number(process.env.PGPORT||5432),database:'sync3d_fixture',
  user:'sync3d_intake_fixture',password:'local-only-ci-intake-fixture',max:2,statement_timeout:5000,
  idle_in_transaction_session_timeout:5000,connectionTimeoutMillis:3000});
const middleware=createIntake({pool,rateSecret:Buffer.alloc(32,19),verifiedPeer:directPeer});
const server=createServer((q,s)=>middleware(q,s,()=>{s.writeHead(404);s.end()}));
try {
  await assert.rejects(pool.query('SELECT id FROM sync3d_reporting.reports'),e=>e.code==='42501');
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  const endpoint='http://127.0.0.1:'+server.address().port+'/v1/sync3d/reports';
  const report={report_id:randomUUID(),category:'other',surface:'photo',comment:'synthetic HTTP PostgreSQL fixture',app_version:'6.19.0'};
  const send=async value=>{
    const resp=await fetch(endpoint,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(value)});
    return {status:resp.status,body:await resp.json()};
  };
  assert.deepEqual(await send(report),{status:201,body:{report_id:report.report_id,status:'received'}});
  assert.deepEqual(await send(report),{status:200,body:{report_id:report.report_id,status:'received'}});
  assert.deepEqual(await send({...report,comment:'changed'}),{status:409,body:{error:'id_conflict'}});
  assert.deepEqual(await send({...report,app_version:'invalid'}),{status:400,body:{error:'invalid_report'}});
  console.log('Real HTTP-to-PostgreSQL check: 201, 200 retry, 409 conflict, 400 rejection; writer role cannot SELECT reports.');
} finally {
  if(server.listening)await new Promise(resolve=>server.close(resolve));
  await pool.end();
}
