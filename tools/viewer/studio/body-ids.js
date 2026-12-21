// The GLB parser is also used by the demo generators. Keep it independent
// of their import graph and whitelist the metadata that may select a rig.
const supported=new Set(('rabbit otter frog squirrel giraffe snake lizard crab human face ape humanoid quad beast horse bird dragon '+
  'fish shark dolphin whale octopus turtle leviath car bike boat plane heli').split(' '));
export const validProfile=id=>supported.has(id);
