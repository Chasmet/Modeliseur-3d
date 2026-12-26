import test from 'node:test';
import assert from 'node:assert/strict';
import {inspectAsset, compareAssets} from './audit.js';
import {compressGlb, readGlb} from '../lossless-glb.js';
import {inspect, writeGLB} from '../studio/codec.js';
import {sampleBody, make, attach, measureSupport} from '../studio/pipeline.js';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';

const align = n => Math.ceil(n / 4) * 4;
const clone = value => JSON.parse(JSON.stringify(value));
const find = (report, id) => report.checks.find(item => item.id === id);
function repack(doc, bin) {
  const json = new TextEncoder().encode(JSON.stringify(doc)), meta = align(json.length);
  const bytes = new Uint8Array(28 + meta + align(bin.length)), view = new DataView(bytes.buffer);
  [0x46546c67, 2, bytes.length, meta, 0x4e4f534a].forEach((value, i) => view.setUint32(i * 4, value, true));
  bytes.fill(32, 20, 20 + meta); bytes.set(json, 20);
  view.setUint32(20 + meta, align(bin.length), true);
  view.setUint32(24 + meta, 0x004e4942, true); bytes.set(bin, 28 + meta);
  return bytes;
}
function changed(input, update) {
  const original = readGlb(input), doc = clone(original.doc), bin = new Uint8Array(original.bin);
  update(doc, bin);
  return repack(doc, bin);
}
function animated() {
  const sample = sampleBody('human'), source = inspect(sample.buffer);
  const rig = attach(source, 'human', {}, sample);
  const project = {profile: 'human', bones: rig.bones, support: measureSupport(source, rig, 'human')};
  return new Uint8Array(writeGLB(source, rig, ['idle', 'walk'].map(id =>
    make(project, id, 1, true)), false, 'human'));
}
const original = animated();

test('Audit : conservation exacte du GLB animé et rapport Khronos réel', async () => {
  const source = await inspectAsset(original);
  assert.equal(source.ok, true, source.errors.join('\n'));
  assert.equal(source.validator.numErrors, 0);
  assert.equal(source.counts.animations, 2);
  assert.ok(source.counts.bones >= 50);
  assert.deepEqual(source.animations.map(a => a.name), ['idle', 'walk']);
  assert.ok(source.animations.every(a => a.valid && a.duration > 0 && a.channels > 0));
  const compressed = await compressGlb(original);
  assert.ok(compressed.bytes);
  const report = await compareAssets(original, compressed.bytes);
  assert.equal(report.ok, true, report.errors.join('\n'));
  assert.equal(report.exactData, true);
  assert.equal(report.exactMetadata, true);
  assert.equal(find(report, 'animations').status, 'pass');
  assert.equal(find(report, 'skeleton').status, 'pass');
  assert.deepEqual(report.original.animations, report.candidate.animations);
  assert.deepEqual(report.original.counts, report.candidate.counts);
});

test('Audit : une animation supprimée est une erreur même si le GLB reste valide', async () => {
  const candidate = changed(original, doc => doc.animations.pop());
  const report = await compareAssets(original, candidate);
  assert.equal(report.candidate.ok, true, report.candidate.errors.join('\n'));
  assert.equal(report.ok, false);
  assert.equal(find(report, 'animations').status, 'fail');
  assert.equal(report.original.counts.animations, 2);
  assert.equal(report.candidate.counts.animations, 1);
});

test('Audit : une valeur d’animation modifiée est détectée à nombre de clips égal', async () => {
  const candidate = changed(original, (doc, bin) => {
    const accessor = doc.accessors[doc.animations[0].samplers[0].output];
    const offset = (doc.bufferViews[accessor.bufferView].byteOffset ?? 0) + (accessor.byteOffset ?? 0);
    const bytes = new DataView(bin.buffer);
    bytes.setFloat32(offset, bytes.getFloat32(offset, true) + .125, true);
  });
  const report = await compareAssets(original, candidate);
  assert.equal(report.original.counts.animations, report.candidate.counts.animations);
  assert.equal(report.ok, false);
  assert.equal(find(report, 'animations').status, 'fail');
  assert.equal(find(report, 'binary').status, 'fail');
  assert.ok(report.changedViews.length);
});

test('Audit : temps non croissants et cibles d’animation inexistantes bloquent la validation', async () => {
  const badTime = changed(original, (doc, bin) => {
    const accessor = doc.accessors[doc.animations[0].samplers[0].input];
    const offset = (doc.bufferViews[accessor.bufferView].byteOffset ?? 0) + (accessor.byteOffset ?? 0);
    const bytes = new DataView(bin.buffer);
    bytes.setFloat32(offset + 4, bytes.getFloat32(offset, true), true);
  });
  const result = await inspectAsset(badTime);
  assert.equal(result.ok, false);
  assert.equal(result.animations[0].valid, false);
  assert.equal(result.animations[0].duration, null);
  assert.ok(result.validator.messages.some(message => message.code === 'ACCESSOR_ANIMATION_INPUT_NON_INCREASING'));
  const badTarget = changed(original, doc => {
    doc.animations[0].channels[0].target.node = doc.nodes.length + 100;
  });
  const targetReport = await inspectAsset(badTarget);
  assert.equal(targetReport.ok, false);
  assert.ok(targetReport.validator.numErrors > 0);
  const sameBroken = await compareAssets(badTime, badTime);
  assert.equal(sameBroken.ok, false, 'des données identiques mais invalides ne doivent pas être certifiées');
  assert.notEqual(find(sameBroken, 'animations').status, 'pass');
});

test('Audit : noms d’os, articulations et influences modifiés sont détectés', async () => {
  const renamed = changed(original, doc => {
    doc.nodes[doc.skins[0].joints[0]].name = 'Os modifié';
  });
  const report = await compareAssets(original, renamed);
  assert.equal(report.candidate.ok, true);
  assert.equal(report.ok, false);
  assert.equal(find(report, 'skeleton').status, 'fail');
  assert.equal(report.original.counts.bones, report.candidate.counts.bones);
  const brokenJoint = changed(original, doc => { doc.skins[0].joints[0] = doc.nodes.length + 10; });
  const broken = await inspectAsset(brokenJoint);
  assert.equal(broken.ok, false);
  assert.ok(broken.validator.numErrors > 0);
  const changedWeight = changed(original, (doc, bin) => {
    const accessor = doc.accessors[doc.meshes[0].primitives[0].attributes.WEIGHTS_0];
    const view = doc.bufferViews[accessor.bufferView];
    bin[(view.byteOffset ?? 0) + (accessor.byteOffset ?? 0)] ^= 1;
  });
  const weightReport = await compareAssets(original, changedWeight);
  assert.equal(weightReport.ok, false);
  assert.equal(find(weightReport, 'skeleton').status, 'fail');
});

const red = new Uint8Array(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==', 'base64'));
const green = new Uint8Array(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNg+M/wHwAEAQH/cetH5QAAAABJRU5ErkJggg==', 'base64'));
function textured() {
  const model = readGlb(original), doc = clone(model.doc);
  const count = doc.accessors[doc.meshes[0].primitives[0].attributes.POSITION].count;
  const imageOffset = align(model.bin.length), uvOffset = align(imageOffset + red.length);
  const uv = new Uint8Array(count * 8), bin = new Uint8Array(uvOffset + uv.length);
  bin.set(model.bin); bin.set(red, imageOffset); bin.set(uv, uvOffset);
  const imageView = doc.bufferViews.length;
  doc.bufferViews.push({buffer: 0, byteOffset: imageOffset, byteLength: red.length});
  const uvView = doc.bufferViews.length;
  doc.bufferViews.push({buffer: 0, byteOffset: uvOffset, byteLength: uv.length, target: 34962});
  const uvAccessor = doc.accessors.length;
  doc.accessors.push({bufferView: uvView, componentType: 5126, count, type: 'VEC2'});
  doc.meshes[0].primitives[0].attributes.TEXCOORD_0 = uvAccessor;
  doc.images = [{name: 'Couleur originale', bufferView: imageView, mimeType: 'image/png'}];
  doc.textures = [{source: 0}];
  doc.materials[0].pbrMetallicRoughness.baseColorTexture = {index: 0};
  doc.buffers[0].byteLength = bin.length;
  return repack(doc, bin);
}

test('Audit : images embarquées et paramètres des matériaux comparés effectivement', async () => {
  const source = textured();
  const compressed = await compressGlb(source);
  const good = await compareAssets(source, compressed.bytes);
  assert.equal(good.ok, true, good.errors.join('\n'));
  assert.equal(find(good, 'appearance').status, 'pass');
  const recolored = changed(source, (doc, bin) => {
    const view = doc.bufferViews[doc.images[0].bufferView];
    bin.set(green, view.byteOffset);
  });
  const different = await compareAssets(source, recolored);
  assert.equal(different.candidate.ok, true, different.candidate.errors.join('\n'));
  assert.equal(different.original.counts.images, different.candidate.counts.images);
  assert.equal(different.ok, false);
  assert.equal(find(different, 'appearance').status, 'fail');
  const material = changed(source, doc => { doc.materials[0].doubleSided = !doc.materials[0].doubleSided; });
  const materialReport = await compareAssets(source, material);
  assert.equal(materialReport.ok, false);
  assert.equal(find(materialReport, 'appearance').status, 'fail');
});

test('Audit : les éléments absents à l’origine ne sont pas annoncés conservés', async () => {
  const source = new Uint8Array(sampleBody('human').buffer);
  const report = await compareAssets(source, source);
  assert.equal(report.ok, true, report.errors.join('\n'));
  assert.equal(report.original.counts.animations, 0);
  assert.equal(report.original.counts.skins, 0);
  assert.equal(find(report, 'animations').status, 'na');
  assert.equal(find(report, 'skeleton').status, 'na');
});

test('Audit : les temps d’animation sparse sont lus, validés et conservés', async () => {
  const model = readGlb(original), doc = clone(model.doc);
  const accessor = doc.accessors[doc.animations[0].samplers[0].input];
  const oldView = doc.bufferViews[accessor.bufferView];
  const data = new DataView(model.bin.buffer, model.bin.byteOffset, model.bin.byteLength);
  const values = new Float32Array(accessor.count), indices = new Uint16Array(accessor.count);
  for (let i = 0; i < accessor.count; i++) {
    values[i] = data.getFloat32((oldView.byteOffset ?? 0) + (accessor.byteOffset ?? 0) + 4 * i, true);
    indices[i] = i;
  }
  const indexOffset = align(model.bin.length), valueOffset = align(indexOffset + indices.byteLength);
  const bin = new Uint8Array(valueOffset + values.byteLength);
  bin.set(model.bin); bin.set(new Uint8Array(indices.buffer), indexOffset);
  bin.set(new Uint8Array(values.buffer), valueOffset);
  const indexView = doc.bufferViews.length;
  doc.bufferViews.push({buffer: 0, byteOffset: indexOffset, byteLength: indices.byteLength});
  const valueView = doc.bufferViews.length;
  doc.bufferViews.push({buffer: 0, byteOffset: valueOffset, byteLength: values.byteLength});
  delete accessor.bufferView; delete accessor.byteOffset;
  accessor.sparse = {count: accessor.count, indices: {bufferView: indexView, componentType: 5123},
    values: {bufferView: valueView}};
  doc.buffers[0].byteLength = bin.length;
  const source = repack(doc, bin), compressed = await compressGlb(source);
  const report = await compareAssets(source, compressed.bytes ?? source);
  assert.equal(report.ok, true, report.errors.join('\n'));
  assert.equal(report.original.animations[0].duration, values[values.length - 1]);
  assert.equal(find(report, 'animations').status, 'pass');
});

test('Audit : erreurs de conteneur et allocations logiques démesurées sont refusées', async () => {
  const truncated = await inspectAsset(original.subarray(0, original.length - 4));
  assert.equal(truncated.ok, false);
  assert.equal(find(truncated, 'gltf').status, 'fail');
  const oversized = changed(original, doc => {
    doc.accessors[0].count = Number.MAX_SAFE_INTEGER;
    delete doc.accessors[0].bufferView;
  });
  const result = await inspectAsset(oversized);
  assert.equal(result.ok, false);
  assert.equal(result.validator, null, 'refus avant de charger le validateur');
  const brokenRange = changed(original, doc => { doc.accessors[0].byteOffset = 64000000; });
  assert.equal((await inspectAsset(brokenRange)).ok, false);
});

test('Audit : une extension non couverte ne reçoit pas une certification complète', async () => {
  const source = changed(original, doc => { doc.extensionsUsed = ['KHR_texture_basisu']; });
  const report = await inspectAsset(source);
  assert.equal(report.ok, true, report.errors.join('\n'));
  assert.equal(report.coverageComplete, false);
  assert.equal(find(report, 'gltf').status, 'warn');
  assert.ok(report.warnings.some(warning => warning.includes('KHR_texture_basisu')));
});

test('Audit : un sampler inutilisé ne prolonge pas la durée de lecture annoncée', async () => {
  const source = changed(original, doc => {
    // idle lasts longer than walk, but this sampler has no channel in walk.
    doc.animations[1].samplers.push(clone(doc.animations[0].samplers[0]));
  });
  const report = await inspectAsset(source);
  assert.equal(report.ok, true, report.errors.join('\n'));
  const loaded = await new GLTFLoader().parseAsync(source.buffer, '');
  assert.equal(report.animations[1].duration, loaded.animations[1].duration);
  assert.ok(report.animations[0].duration > report.animations[1].duration);
  const compressed = await compressGlb(source);
  assert.equal((await compareAssets(source, compressed.bytes)).ok, true);
});
