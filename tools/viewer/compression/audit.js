// Technical checks for the Compression workshop. No animation is regenerated.
// The official Khronos validator checks the logical GLB after Meshopt decoding;
// preservation is checked separately against every original data block and field.
import {validateBytes, supportedExtensions, version} from 'gltf-validator';
import {readGlb, expandGlb} from '../lossless-glb.js';

const LIMIT = 64 * 1024 * 1024;
const MAX_ISSUES = 512;
const MAX_DETAILS = 40;
const list = value => Array.isArray(value) ? value : [];
const copy = value => JSON.parse(JSON.stringify(value));
const align4 = value => Math.ceil(value / 4) * 4;
const safeInt = (value, min = 0, max = LIMIT) =>
  Number.isSafeInteger(value) && value >= min && value <= max;
const assert = (condition, message) => { if (!condition) throw new Error(message); };
const normal = value => Array.isArray(value) ? value.map(normal) :
  value && typeof value === 'object' ?
    Object.fromEntries(Object.keys(value).sort().map(key => [key, normal(value[key])])) : value;
const sameJSON = (a, b) => JSON.stringify(normal(a)) === JSON.stringify(normal(b));
const bytesEqual = (a, b) => {
  if (a.length !== b.length) return false;
  for (let i = 0; i < a.length; i++) if (a[i] !== b[i]) return false;
  return true;
};
const check = (id, status, title, detail) => ({id, status, title, detail});
const countsOf = doc => ({
  animations: list(doc.animations).length,
  skins: list(doc.skins).length,
  bones: new Set(list(doc.skins).flatMap(skin => list(skin?.joints))).size,
  images: list(doc.images).length,
  textures: list(doc.textures).length,
  materials: list(doc.materials).length,
  meshes: list(doc.meshes).length,
  nodes: list(doc.nodes).length
});
const emptyCounts = () => countsOf({});
const detail = error => String(error?.message ?? error ?? 'Vérification impossible.').slice(0, 700);
const reportMessages = messages => messages.slice(0, MAX_DETAILS).map(issue =>
  '[' + issue.code + '] ' + (issue.pointer ? issue.pointer + ' : ' : '') + issue.message);

function dataRange(model, viewIndex, offset, count, stride, lastBytes) {
  assert(safeInt(viewIndex, 0, model.doc.bufferViews.length - 1),
    'Référence de bloc de données invalide.');
  const view = model.doc.bufferViews[viewIndex];
  assert(safeInt(offset) && safeInt(count, 1) && safeInt(stride, 1) &&
    safeInt(lastBytes, 1) && stride >= lastBytes,
  'Disposition des données invalide.');
  const length = (count - 1) * stride + lastBytes;
  assert(Number.isSafeInteger(length) && offset + length <= view.byteLength,
    'Un accès aux données dépasse son bloc binaire.');
  return {viewIndex, start: (view.byteOffset ?? 0) + offset, count, stride, lastBytes, length};
}

// Bound allocations/work before passing untrusted data to the validator. Sparse
// accessors may describe much more data than is physically stored in the GLB.
function guardAccessors(model) {
  const doc = model.doc;
  for (const key of ['accessors', 'animations', 'skins', 'nodes', 'meshes', 'images',
    'textures', 'materials', 'samplers', 'scenes']) {
    assert(doc[key] === undefined || Array.isArray(doc[key]), key + ' doit être une liste.');
  }
  const components = {5120: 1, 5121: 1, 5122: 2, 5123: 2, 5125: 4, 5126: 4};
  const shapes = {SCALAR: [1, 1], VEC2: [1, 2], VEC3: [1, 3], VEC4: [1, 4],
    MAT2: [2, 2], MAT3: [3, 3], MAT4: [4, 4]};
  let work = 0;
  model._accessors = list(doc.accessors).map((accessor, index) => {
    const size = components[accessor?.componentType], shape = shapes[accessor?.type];
    assert(size && shape && safeInt(accessor.count, 1),
      'Format ou taille d’accès invalide : accessor ' + index + '.');
    const [columns, rows] = shape;
    const columnBytes = columns > 1 ? align4(rows * size) : rows * size;
    const elementBytes = columns * columnBytes;
    const lastBytes = (columns - 1) * columnBytes + rows * size;
    work += accessor.count * elementBytes;
    assert(Number.isSafeInteger(work) && work <= LIMIT * 4,
      'Trop de données logiques à vérifier sur le téléphone (limite de 256 Mio).');
    const descriptor = {accessor, elementBytes, lastBytes, base: null, sparse: null};
    if (accessor.bufferView !== undefined) {
      const view = doc.bufferViews[accessor.bufferView];
      assert(view, 'Bloc introuvable pour accessor ' + index + '.');
      descriptor.base = dataRange(model, accessor.bufferView, accessor.byteOffset ?? 0,
        accessor.count, view.byteStride ?? elementBytes, lastBytes);
    } else {
      assert((accessor.byteOffset ?? 0) === 0, 'Offset sans bloc de données.');
    }
    if (accessor.sparse !== undefined) {
      const sparse = accessor.sparse;
      assert(sparse && safeInt(sparse.count, 1, accessor.count),
        'Nombre de valeurs sparse invalide.');
      const indexSize = {5121: 1, 5123: 2, 5125: 4}[sparse.indices?.componentType];
      assert(indexSize && sparse.values, 'Indices sparse invalides.');
      descriptor.sparse = {
        indices: dataRange(model, sparse.indices.bufferView, sparse.indices.byteOffset ?? 0,
          sparse.count, indexSize, indexSize),
        values: dataRange(model, sparse.values.bufferView, sparse.values.byteOffset ?? 0,
          sparse.count, elementBytes, lastBytes),
        indexSize, count: sparse.count
      };
      const view = new DataView(model.bin.buffer, model.bin.byteOffset, model.bin.byteLength);
      let previous = -1;
      for (let i = 0; i < sparse.count; i++) {
        const offset = descriptor.sparse.indices.start + i * indexSize;
        const value = indexSize === 1 ? view.getUint8(offset) :
          indexSize === 2 ? view.getUint16(offset, true) : view.getUint32(offset, true);
        assert(value > previous && value < accessor.count, 'Indices sparse hors ordre ou hors limites.');
        previous = value;
      }
    }
    return descriptor;
  });
}

function animationTimes(model, accessorIndex) {
  const descriptor = model._accessors[accessorIndex];
  assert(descriptor && descriptor.accessor.type === 'SCALAR' &&
    descriptor.accessor.componentType === 5126,
  'Les instants d’animation doivent être des nombres flottants scalaires.');
  const {accessor, base, sparse} = descriptor;
  const data = new DataView(model.bin.buffer, model.bin.byteOffset, model.bin.byteLength);
  let sparseAt = 0, first = 0, previous = -1;
  const sparseIndex = i => {
    const offset = sparse.indices.start + i * sparse.indexSize;
    return sparse.indexSize === 1 ? data.getUint8(offset) :
      sparse.indexSize === 2 ? data.getUint16(offset, true) : data.getUint32(offset, true);
  };
  let nextSparse = sparse ? sparseIndex(0) : -1;
  for (let i = 0; i < accessor.count; i++) {
    let value = base ? data.getFloat32(base.start + i * base.stride, true) : 0;
    if (i === nextSparse) {
      value = data.getFloat32(sparse.values.start + sparseAt * sparse.values.stride, true);
      sparseAt++;
      nextSparse = sparseAt < sparse.count ? sparseIndex(sparseAt) : -1;
    }
    assert(Number.isFinite(value) && value >= 0 && value > previous,
      'Instants d’animation invalides : valeurs négatives, non finies ou non croissantes.');
    if (i === 0) first = value;
    previous = value;
  }
  return {start: first, end: previous, keyframes: accessor.count};
}

function animationList(model, errors) {
  const timeCache = new Map();
  return list(model.doc.animations).map((animation, index) => {
    const result = {index, name: typeof animation?.name === 'string' && animation.name ?
      animation.name : 'Animation ' + (index + 1), duration: 0,
    channels: list(animation?.channels).length, samplers: list(animation?.samplers).length,
    keyframes: 0, valid: true};
    try {
      assert(result.channels > 0 && result.samplers > 0, 'Animation sans piste ou sans données.');
      const referenced = new Set(animation.channels.map(channel => channel?.sampler));
      assert([...referenced].every(sampler => safeInt(sampler, 0, result.samplers - 1)),
        'Un canal référence des données d’animation inexistantes.');
      for (const [samplerIndex, sampler] of animation.samplers.entries()) {
        if (!timeCache.has(sampler?.input)) timeCache.set(sampler?.input,
          animationTimes(model, sampler?.input));
        const times = timeCache.get(sampler.input);
        // An unused sampler is preserved and checked, but it does not extend the
        // playable animation. GLTFLoader computes duration from bound channels.
        if (referenced.has(samplerIndex)) {
          result.duration = Math.max(result.duration, times.end);
          result.keyframes += times.keyframes;
        }
      }
    } catch (error) {
      result.valid = false;
      result.duration = null;
      errors.push('Animation ' + (index + 1) + ' : ' + detail(error));
    }
    return result;
  });
}

function inspectionChecks(result) {
  const {counts, ok, coverageComplete} = result;
  const dataStatus = ok ? (coverageComplete ? 'pass' : 'warn') : 'warn';
  return [
    check('animations', counts.animations ? (result.animations.some(a => !a.valid) ? 'fail' : dataStatus) : 'na',
      counts.animations ? 'Animations détectées et analysées' : 'Aucune animation dans ce fichier',
      counts.animations ? counts.animations + ' animation(s) ; instants, canaux, formats et références contrôlés. ' +
        (ok ? '' : 'La validation globale comporte des erreurs.') :
        'Ce modèle est statique ; aucune animation ne peut être testée.'),
    check('skeleton', counts.skins ? dataStatus : 'na',
      counts.skins ? 'Squelette analysé' : 'Aucun squelette dans ce fichier',
      counts.skins ? counts.skins + ' squelette(s), ' + counts.bones +
        ' os distincts ; jointures, matrices de liaison et poids contrôlés par le validateur.' :
        'Aucune structure de skinning déclarée ; les animations de nœuds restent possibles.'),
    check('appearance', counts.images + counts.textures + counts.materials ? dataStatus : 'na',
      'Textures et matériaux analysés',
      counts.images + ' image(s), ' + counts.textures + ' texture(s), ' + counts.materials +
        ' matériau(x). En-têtes et références vérifiés dans la limite des extensions prises en charge.'),
    check('geometry', counts.meshes ? dataStatus : 'na', 'Géométrie analysée',
      counts.meshes ? counts.meshes + ' maillage(s) ; accès aux données, attributs et indices contrôlés.' :
        'Aucun maillage n’est déclaré dans le GLB.'),
    check('gltf', !ok ? 'fail' : !coverageComplete || result.warnings.length ? 'warn' : 'pass',
      ok ? 'Contrôle technique du GLB terminé' : 'Fichier GLB non validé',
      !ok ? result.errors.slice(0, 3).join('\n') :
        !coverageComplete ? 'Les données de base sont valides ; certaines extensions ne sont pas entièrement couvertes par le validateur.' :
          result.warnings.length ? 'Aucune erreur bloquante ; des avertissements sont détaillés dans le rapport.' :
            'Aucune erreur de conformité glTF 2.0 détectée. La lecture 3D est contrôlée séparément.')
  ];
}

/** Returns serializable summaries plus _model/_bytes for in-worker comparisons. */
export async function inspectAsset(input, progress = () => {}) {
  const result = {ok: false, byteLength: 0, compressed: false, counts: emptyCounts(),
    animations: [], checks: [], warnings: [], errors: [], coverageComplete: false,
    validator: null, _model: null, _bytes: null};
  try {
    progress('Lecture et contrôle du conteneur GLB…');
    const bytes = input instanceof Uint8Array ? input : new Uint8Array(input);
    result.byteLength = bytes.byteLength;
    const container = readGlb(bytes);
    result.compressed = container.compressed;
    const logical = container.compressed ? await expandGlb(bytes) : bytes;
    const model = container.compressed ? readGlb(logical) : container;
    guardAccessors(model);
    result._model = model;
    result._bytes = logical;
    result.counts = countsOf(model.doc);
    result.animations = animationList(model, result.errors);
    progress('Validation technique des animations, du squelette et des matériaux…');
    const validation = await validateBytes(logical, {
      format: 'glb', maxIssues: MAX_ISSUES, writeTimestamp: false,
      externalResourceFunction: () => Promise.reject(new Error('Ressource externe refusée.'))
    });
    const issues = validation.issues;
    assert(issues && safeInt(issues.numErrors, 0, Number.MAX_SAFE_INTEGER),
      'Le validateur n’a pas fourni de résultat exploitable.');
    const messages = list(issues.messages);
    const unsupported = list(model.doc.extensionsUsed).filter(extension =>
      !supportedExtensions().includes(extension));
    const partial = messages.filter(issue =>
      issue.code === 'UNSUPPORTED_EXTENSION' || issue.code === 'INCOMPLETE_EXTENSION_SUPPORT');
    result.coverageComplete = unsupported.length === 0 && partial.length === 0 && !issues.truncated;
    result.errors.push(...reportMessages(messages.filter(issue => issue.severity === 0)));
    if (issues.numErrors && !result.errors.length)
      result.errors.push(issues.numErrors + ' erreur(s) signalée(s) par le validateur.');
    result.warnings.push(...reportMessages(messages.filter(issue => issue.severity === 1)));
    for (const extension of unsupported)
      result.warnings.push('Couverture partielle : extension ' + extension + ' non vérifiée par Khronos.');
    result.warnings.push(...reportMessages(partial));
    if (issues.truncated) result.errors.push(
      'Le rapport a atteint ' + MAX_ISSUES + ' diagnostics. La validation exhaustive ne peut pas être certifiée.');
    result.validator = {
      version: validation.validatorVersion ?? version(), numErrors: issues.numErrors,
      numWarnings: issues.numWarnings ?? 0, numInfos: issues.numInfos ?? 0,
      numHints: issues.numHints ?? 0, truncated: !!issues.truncated,
      messages: messages.slice(0, MAX_ISSUES)
    };
    result.ok = result.errors.length === 0;
    result.checks = inspectionChecks(result);
  } catch (error) {
    result.errors.push(detail(error));
    result.checks = [check('gltf', 'fail', 'GLB invalide ou non vérifiable', detail(error))];
  }
  return result;
}

function normalizedDocument(doc) {
  const normalized = copy(doc);
  // Only physical storage placement may differ. Accessor layouts, names, extras,
  // extensions, hierarchy and all other JSON fields are part of the proof.
  delete normalized.buffers[0].byteLength;
  for (const view of normalized.bufferViews) {
    delete view.buffer;
    delete view.byteOffset;
  }
  return normalized;
}

const viewBytes = (model, index) => {
  const view = model.doc.bufferViews[index];
  return view ? model.bin.subarray(view.byteOffset ?? 0, (view.byteOffset ?? 0) + view.byteLength) : null;
};
const primitives = doc => list(doc.meshes).flatMap(mesh => list(mesh?.primitives));
const refsFor = (doc, kind) => {
  const refs = new Set();
  if (kind === 'animations')
    for (const animation of list(doc.animations)) for (const sampler of list(animation?.samplers)) {
      refs.add(sampler?.input); refs.add(sampler?.output);
    }
  if (kind === 'skeleton') {
    for (const skin of list(doc.skins)) if (skin?.inverseBindMatrices !== undefined)
      refs.add(skin.inverseBindMatrices);
    for (const primitive of primitives(doc))
      for (const [key, index] of Object.entries(primitive?.attributes ?? {}))
        if (/^(JOINTS|WEIGHTS)_\d+$/.test(key)) refs.add(index);
  }
  if (kind === 'geometry') for (const primitive of primitives(doc)) {
    for (const index of Object.values(primitive?.attributes ?? {})) refs.add(index);
    if (primitive?.indices !== undefined) refs.add(primitive.indices);
    for (const target of list(primitive?.targets)) for (const index of Object.values(target ?? {}))
      refs.add(index);
  }
  return refs;
};

function compareData(original, candidate) {
  const changedViews = [];
  const count = Math.max(original.doc.bufferViews.length, candidate.doc.bufferViews.length);
  const equalViews = new Map();
  for (let i = 0; i < count; i++) {
    const a = viewBytes(original, i), b = viewBytes(candidate, i);
    const equal = !!a && !!b && bytesEqual(a, b);
    equalViews.set(i, equal);
    if (!equal) changedViews.push(i);
  }
  function rangeEqual(a, b) {
    if (!a || !b) return a === b;
    if (a.count !== b.count || a.stride !== b.stride || a.lastBytes !== b.lastBytes) return false;
    if (a.viewIndex === b.viewIndex && equalViews.get(a.viewIndex)) return true;
    if (a.stride === a.lastBytes)
      return bytesEqual(original.bin.subarray(a.start, a.start + a.length),
        candidate.bin.subarray(b.start, b.start + b.length));
    for (let i = 0; i < a.count; i++) {
      const x = a.start + i * a.stride, y = b.start + i * b.stride;
      if (!bytesEqual(original.bin.subarray(x, x + a.lastBytes),
        candidate.bin.subarray(y, y + b.lastBytes))) return false;
    }
    return true;
  }
  const equalAccessors = new Map();
  function accessorEqual(index) {
    if (equalAccessors.has(index)) return equalAccessors.get(index);
    const a = original._accessors[index], b = candidate._accessors[index];
    let equal = !!a && !!b && sameJSON(a.accessor, b.accessor) && rangeEqual(a.base, b.base);
    if (equal && (a.sparse || b.sparse))
      equal = !!a.sparse && !!b.sparse && rangeEqual(a.sparse.indices, b.sparse.indices) &&
        rangeEqual(a.sparse.values, b.sparse.values);
    equalAccessors.set(index, equal);
    return equal;
  }
  const refsEqual = kind => {
    const a = refsFor(original.doc, kind), b = refsFor(candidate.doc, kind);
    return a.size === b.size && [...a].every(index => b.has(index) && accessorEqual(index));
  };
  return {changedViews, equalViews, refsEqual};
}

function comparisonCheck(id, present, equal, sourceValid, title, success, failure) {
  if (!equal) return check(id, 'fail', title + ' : différence détectée', failure);
  if (!present) return check(id, 'na', title + ' : absent à l’origine', 'Aucun élément de ce type dans les deux fichiers.');
  if (!sourceValid) return check(id, 'warn', title + ' : données identiques, validation incomplète',
    success + ' La validité technique de l’ensemble du fichier n’a pas été établie.');
  return check(id, 'pass', title + (id === 'animations' ? ' conservées' : ' conservés'), success);
}

/** Compares logical contents, not just counts or the appearance of a preview. */
export async function compareAssets(originalBytes, candidateBytes, progress = () => {}) {
  const original = await inspectAsset(originalBytes, text => progress('Original · ' + text));
  const candidate = await inspectAsset(candidateBytes, text => progress('Copie · ' + text));
  const result = {ok: false, original, candidate, checks: [], warnings: [
    ...original.warnings.map(text => 'Original : ' + text),
    ...candidate.warnings.map(text => 'Copie : ' + text)
  ], errors: [
    ...original.errors.map(text => 'Original : ' + text),
    ...candidate.errors.map(text => 'Copie : ' + text)
  ], changedViews: [], exactData: false, exactMetadata: false};
  if (!original._model || !candidate._model) {
    result.checks = [check('gltf', 'fail', 'Comparaison impossible',
      'Les deux fichiers doivent pouvoir être décodés et analysés avant de conclure à leur conservation.')];
    return result;
  }
  try {
    progress('Comparaison exacte des données originales et décompressées…');
    const a = original._model, b = candidate._model, d = compareData(a, b);
    result.changedViews = d.changedViews;
    result.exactData = d.changedViews.length === 0;
    result.exactMetadata = sameJSON(normalizedDocument(a.doc), normalizedDocument(b.doc));
    const sourceValid = original.ok && candidate.ok;
    const animations = sameJSON(a.doc.animations, b.doc.animations) && d.refsEqual('animations');
    const skeleton = sameJSON(a.doc.skins, b.doc.skins) &&
      (!(original.counts.skins || candidate.counts.skins) ||
        sameJSON(a.doc.nodes, b.doc.nodes) && d.refsEqual('skeleton'));
    const appearance = ['images', 'textures', 'samplers', 'materials'].every(key => sameJSON(a.doc[key], b.doc[key])) &&
      sameJSON(primitives(a.doc).map(p => [p?.material, p?.extensions]),
        primitives(b.doc).map(p => [p?.material, p?.extensions])) &&
      list(a.doc.images).every(image => d.equalViews.get(image?.bufferView) === true);
    const geometry = sameJSON(a.doc.meshes, b.doc.meshes) && d.refsEqual('geometry');
    result.checks = [
      comparisonCheck('animations', original.counts.animations, animations, sourceValid,
        'Animations', original.counts.animations +
          ' animation(s) : noms, canaux, interpolation, instants et valeurs des images clés identiques.',
        'Une animation, une piste, une référence ou une donnée d’animation a été ajoutée, supprimée ou modifiée.'),
      comparisonCheck('skeleton', original.counts.skins, skeleton, sourceValid,
        'Squelettes et articulations', original.counts.skins + ' squelette(s), ' +
          original.counts.bones + ' os : hiérarchie, transformations, matrices de liaison, indices et poids identiques.',
        'Le squelette, la hiérarchie des nœuds, les matrices de liaison ou les influences des os diffèrent.'),
      comparisonCheck('appearance', original.counts.images + original.counts.textures +
        original.counts.materials, appearance, sourceValid, 'Textures et matériaux',
      original.counts.images + ' image(s), ' + original.counts.materials +
        ' matériau(x) : images comparées octet pour octet, paramètres et liaisons identiques.',
      'Une image, un matériau, un réglage de texture ou une liaison de matériau diffère.'),
      comparisonCheck('geometry', original.counts.meshes, geometry, sourceValid, 'Maillages et cibles de déformation',
        'Topologie, sommets, attributs, indices et cibles de déformation identiques.',
        'Le maillage, ses attributs, ses indices ou ses cibles de déformation diffèrent.'),
      check('binary', result.exactData ? 'pass' : 'fail',
        result.exactData ? 'Tous les blocs binaires sont identiques' : 'Données binaires modifiées',
        result.exactData ? a.doc.bufferViews.length + ' bloc(s) comparé(s) octet pour octet après décompression.' :
          'Blocs différents : ' + d.changedViews.slice(0, MAX_DETAILS).join(', ') +
            (d.changedViews.length > MAX_DETAILS ? '…' : '') + '.'),
      check('metadata', result.exactMetadata ? 'pass' : 'fail',
        result.exactMetadata ? 'Structure et métadonnées conservées' : 'Structure ou métadonnées modifiées',
        'Comparaison de tous les champs JSON, sauf les emplacements et tailles physiques nécessaires au stockage compressé.'),
      check('gltf', !sourceValid ? 'fail' :
        !original.coverageComplete || !candidate.coverageComplete || result.warnings.length ? 'warn' : 'pass',
      sourceValid ? 'GLB contrôlé techniquement' : 'GLB non validé',
      !sourceValid ? 'Des erreurs existent dans l’original ou dans la copie ; export définitif bloqué.' :
        !original.coverageComplete || !candidate.coverageComplete ?
          'Le format de base est valide, mais la couverture du validateur est partielle pour certaines extensions.' :
          'Aucune erreur de conformité glTF 2.0 détectée dans les deux fichiers. La visionneuse vérifie séparément leur lecture.')
    ];
    for (const item of result.checks) if (item.status === 'fail')
      result.errors.push(item.title + ' : ' + item.detail);
    result.ok = sourceValid && result.exactData && result.exactMetadata &&
      !result.checks.some(item => item.status === 'fail');
  } catch (error) {
    result.errors.push(detail(error));
    result.checks.push(check('comparison', 'fail', 'Vérification interrompue', detail(error)));
  }
  return result;
}
