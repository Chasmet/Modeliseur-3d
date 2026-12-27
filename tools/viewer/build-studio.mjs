import {build} from 'esbuild';
import {mkdir,readFile,writeFile,copyFile} from 'node:fs/promises';
const out='../../app/src/main/assets/studio';
await mkdir(out,{recursive:true});
await build({entryPoints:['studio/main.js'],bundle:true,format:'iife',minify:true,target:'es2020',outfile:out+'/studio.js'});
await copyFile('studio/index.html',out+'/index.html');
const css=await Promise.all(['studio','console','living/ui'].map(f=>readFile('studio/'+f+'.css','utf8')));
await writeFile(out+'/studio.css',css.join('\n'));
// Normalise trailing spaces in the bundled GLSL source.
const js=await readFile(out+'/studio.js','utf8');
await writeFile(out+'/studio.js',js.replace(/[ \t]+$/gm,''));

const compressionOut='../../app/src/main/assets/compression';
await mkdir(compressionOut,{recursive:true});
await build({entryPoints:['compression.js'],bundle:true,format:'iife',minify:true,target:'es2020',outfile:compressionOut+'/compression.js',legalComments:'inline'});
await build({entryPoints:['compression/worker.js'],bundle:true,format:'iife',minify:true,target:'es2020',outfile:compressionOut+'/compression-worker.js',legalComments:'inline'});
await copyFile('compression/index.html',compressionOut+'/index.html');

// Preserve the full upstream MIT notice from the integrity-pinned npm package.
let license=null;
for(const name of ['LICENSE.md','LICENSE','LICENSE.txt']){
  try{license=await readFile('node_modules/meshoptimizer/'+name,'utf8');break}catch(e){if(e.code!=='ENOENT')throw e}
}
if(!license||!license.includes('Permission is hereby granted'))throw new Error('Meshoptimizer MIT notice missing');
await mkdir('../../app/src/main/assets/licenses',{recursive:true});
await writeFile('../../app/src/main/assets/licenses/meshoptimizer-MIT.txt',license);
const validatorLicense=await readFile('node_modules/gltf-validator/LICENSE','utf8');
const validatorNotices=await readFile('node_modules/gltf-validator/NOTICES','utf8');
if(!validatorLicense.includes('Apache License'))throw new Error('glTF Validator license missing');
await writeFile('../../app/src/main/assets/licenses/gltf-validator.txt',validatorLicense+'\n\n'+validatorNotices);
