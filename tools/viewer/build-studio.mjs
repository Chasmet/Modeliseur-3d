import {build} from 'esbuild';
import {mkdir,readFile,writeFile,copyFile} from 'node:fs/promises';
const out='../../app/src/main/assets/studio';
await mkdir(out,{recursive:true});
await build({entryPoints:['studio/main.js'],bundle:true,format:'iife',minify:true,target:'es2020',outfile:out+'/studio.js'});
await copyFile('studio/index.html',out+'/index.html');
const css=await Promise.all(['studio','console'].map(f=>readFile('studio/'+f+'.css','utf8')));
await writeFile(out+'/studio.css',css.join('\n'));
// Normalise trailing spaces in the bundled GLSL source.
const js=await readFile(out+'/studio.js','utf8');
await writeFile(out+'/studio.js',js.replace(/[ \t]+$/gm,''));
