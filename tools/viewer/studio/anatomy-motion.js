// Articulate the optional deformers in the same clip as the character.
// The body still solves its contacts at full frequency. Small details share
// one, lighter timeline, in phase even at custom playback speeds.
import {Euler,Quaternion} from 'three';
const {min,max,sin,cos,abs,PI}=Math;
const unit=v=>max(0,min(1,v));
const ease=t=>t*t*(3-2*t);
const rise=(t,a,b)=>ease(unit((t-a)/(b-a)));
const pulse=(t,a,b,c,d)=>rise(t,a,b)-rise(t,c,d);
const faceNames='idle look eat bite roar attack_melee air_strike talon_dive claw charge hit shake tail_wag wave rap cheer dance bow point attack_energy chest_beat ground_slam sleep'.split(' ');
const grips='ride ride_fly ride_bike drive pilot pilot_air hang branch_hang swing vine_swing brachiate climb climb_tree climb_rock climb_ladder climb_rope carry pull'.split(' ');
const flight='takeoff fly hover flap glide touchdown talon_dive air_strike wing_slap'.split(' ');
const contact='walk run sprint crouch_walk walk_back strafe_left strafe_right'.split(' ');
const still='idle sleep swim_idle look hang branch_hang'.split(' ');
const sides=['_R','_L'];
const deform=/^(?:Jaw|Eye|LidUpper|Brow|CheekPad|Ear|RibCage|LumbarSide|Gluteus|Thumb|(?:Index|Middle|Ring|Little)(?:Base|Tip)|Deltoid|Biceps|WristTwist|Quadriceps|Soleus|(?:Fore|Hind)(?:Digit[123]|Flexor|Socket|Tendon|Hoof|Heel)|TailBend|TailCurve|TailEnd|(?:Feather|WingRay)[1-6]|Fan[1-5])(?:_[LR])?$/;

// The animal IK solver otherwise allocates and samples identity rotations for
// every facial joint and feather. Trim only a known, strictly appended suffix.
// Never use this shortcut for floorSamples(), which references all joints.
export function primaryBones(bones){
  if(!bones?.some(b=>b.name==='RibCage_L'||b.name==='CheekPad_R'))return bones;
  const first=bones.findIndex(b=>deform.test(b.name));
  if(first<=0)return bones;
  for(let i=0;i<first;i++)if(bones[i].parent>=first)return bones;
  for(let i=first;i<bones.length;i++)if(!deform.test(bones[i].name))return bones;
  return bones.slice(0,first)
}

export function refineClip(clip,bones,profile){
  if(!clip?.tracks?.length||!bones?.some(b=>b.name==='RibCage_L'||b.name==='CheekPad_R'))return clip;
  const detail=new Set(),names=new Map();
  bones.forEach(({name},i)=>{
    names.set(name,i);
    if(deform.test(name))detail.add(i)
  });
  const id=clip.name,body=clip.tracks.filter(tr=>!detail.has(tr.bone));
  const channels=new Map();
  let duration=0;
  for(const tr of body){
    duration=max(duration,tr.times[tr.times.length-1]);
    if(tr.path==='rotation')channels.set(bones[tr.bone].name,tr)
  }
  if(!(duration>0))return clip;
  const upright=['human','humanoid','ape'].includes(profile),bird=profile==='bird',ape=profile==='ape';
  const airborne=flight.includes(id)&&!upright,swim=id.startsWith('swim')||id==='breaststroke';
  const gait=contact.includes(id),quiet=still.includes(id),fast=id==='run'||id==='sprint';
  const hold=grips.includes(id),grasp=id==='grab'||id==='branch_grab'||id==='vine_grab';
  const strike=id==='combo'||id.startsWith('punch')||id==='attack_melee'||id==='ground_slam'||id==='chest_beat';
  const talk=faceNames.includes(id),series=id==='combo'||id==='kick_combo';
  const fingers=hold||grasp||strike||fast||'idle walk wave point mount dismount board exit_vehicle drop vault mantle push clap rap cheer defend attack_energy'.split(' ').includes(id);
  const frames=series?60:airborne||talk?48:32;
  const times=Float32Array.from({length:frames+1},(_,i)=>duration*i/frames);
  const q=new Quaternion(),euler=new Euler(0,0,0,'YXZ');
  const added=new Map(),sampleAt=new Map();
  // Only base rotations are needed for corrective skinning. The studio
  // emits uniformly sampled tracks, so one index per source is enough.
  for(const [name,tr] of channels)sampleAt.set(name,tr.times.length-1);
  const h=bones[names.get('Hips')]?.translation[1];
  const unitLength=abs(h||1);
  let frame=0,t=0;
  function track(name,path){
    const bone=names.get(name);
    if(bone==null)return;
    if(!added.has(bone))added.set(bone,{bone,path,times,values:new Float32Array((frames+1)*(path==='rotation'?4:3))});
    return added.get(bone).values
  }
  function turn(name,x=0,y=0,z=0){
    const values=track(name,'rotation');if(!values)return;
    q.setFromEuler(euler.set(x,y,z,'YXZ')).toArray(values,frame*4)
  }
  function shift(name,x,y,z){
    const values=track(name,'translation');if(!values)return;
    const origin=bones[names.get(name)].translation;
    values[3*frame]=origin[0]+x*unitLength;
    values[3*frame+1]=origin[1]+y*unitLength;
    values[3*frame+2]=origin[2]+z*unitLength
  }
  function flex(name){
    const tr=channels.get(name);
    if(!tr)return 0;
    const x=t*sampleAt.get(name),k=Math.floor(x),j=min(sampleAt.get(name),k+1);
    const amplitude=i=>min(1,2*(1-abs(tr.values[4*i+3]))+.35*abs(tr.values[4*i]));
    return (1-x+k)*amplitude(k)+(x-k)*amplitude(j)
  }
  for(frame=0;frame<=frames;frame++){
    t=frame/frames;
    const a=2*PI*t,s=sin(a),u=.5-.5*cos(a);
    const airbornePart=id==='takeoff'?rise(t,.26,.66):id==='touchdown'?1-rise(t,.26,.67):airborne?1:0;
    const open=id==='takeoff'?rise(t,.044,.27):id==='touchdown'?1-rise(t,.69,.985):1;
    const attack=pulse(t,.113,.311,.578,.886);
    const breathing=(quiet?.0105:swim?.007:fast?.012:.006)*u;
    if(talk){
      let jaw=0;
      if(id==='bite'||id==='attack_melee'&&!upright)jaw=.322*pulse(t,.059,.258,.355,.475)+.022*pulse(t,.754,.84,.9,1);
      else if(id==='eat')jaw=.115*(1-cos(3*a));
      else if(id==='roar'||id==='air_strike')jaw=(.378+.026*sin(9*a))*pulse(t,.185,.412,.711,.946);
      else if(id==='rap')jaw=(.062+.035*sin(6*a)+.054*sin(11*a))*pulse(t,0,.07,.927,1);
      else if(id==='cheer'||id==='chest_beat')jaw=.173*pulse(t,.12,.324,.74,.91);
      else if(id==='hit')jaw=.114*pulse(t,.05,.22,.33,.62);
      else jaw=.019*u;
      turn('Jaw',jaw)
    }
    const spring=pulse(t,.295,.391,.62,.714);
    for(const tag of sides){
      const sign=tag==='_L'?1:-1;
      if(talk){
        const gaze=id==='look'?.24*sin(a+.19):.061*sin(a);
        const blink=id==='sleep'?1:id==='hit'?pulse(t,.045,.141,.32,.5):
          (id==='idle'||id==='look'||id==='wave'||id==='rap')?pulse(t,.59,.63,.641,.688):.12*u;
        const expression=id==='wave'||id==='cheer'||id==='tail_wag'||id==='dance';
        const tense=strike||id==='roar'||id==='bite'||id==='charge';
        turn('Eye'+tag,.028*s,gaze);
        shift('LidUpper'+tag,0,-.041*blink,-.0048*blink);
        shift('Brow'+tag,0,(tense?-.014:expression?.016:.007)*u-sign*.007*gaze,-.002*blink);
        shift('CheekPad'+tag,sign*.002*u,(expression?.015:tense?.009:.004)*u,.003*u);
        turn('Ear'+tag,.036*s,sign*(.063*s+(id==='look'?.282:.11)*pulse(t,.06,.22,.34,.57)),
          sign*(ape?.034:.076)*sin(2*a))
      }
      shift('RibCage'+tag,sign*.59*breathing,.34*breathing,(upright?1:.21)*breathing);
      if(quiet||gait||swim){
        shift('LumbarSide'+tag,sign*.368*breathing,(upright?-.12:-.64)*breathing,.51*breathing)
      }
      if(upright){
        const leg=flex('LowerLeg'+tag),arm=flex('ForeArm'+tag);
        if(!quiet){
          shift('Gluteus'+tag,sign*.004*leg,.003*leg,-.011*leg);
          shift('Quadriceps'+tag,sign*.0024*leg,.003*leg,.011*leg);
          shift('Soleus'+tag,0,.004*leg,-.008*leg);
          shift('Biceps'+tag,sign*.002*arm,.002*arm,.014*arm);
          shift('Deltoid'+tag,sign*.005*arm,.008*flex('UpperArm'+tag),0);
          turn('WristTwist'+tag,0,sign*(.081*arm+.112*flex('Hand'+tag)),0);
          // Keep the entire sole rigid in ground contact. Curl the toes
          // only outside the support interval.
          if(!channels.has('Toe'+tag)&&(swim||id==='fly'||id==='jump'))
            turn('Toe'+tag,id==='jump'?.093*spring:.113*leg+.036*sin(a)*sign)
        }
        if(fingers){
          let grip=.09+.028*s*sign;
          if(grasp)grip=.74*rise(t,.51,.73);
          else if(id==='drop')grip=.74*(1-rise(t,.018,.181));
          else if(hold)grip=.74-.11*u;
          else if(strike||id==='defend'||id==='cheer')grip=.094+.76*pulse(t,0,.158,.813,1);
          else if(fast)grip=.301+.082*s*sign;
          else if(id==='mount'||id==='board')grip=.09+.65*rise(t,.21,.76);
          else if(id==='dismount'||id==='exit_vehicle')grip=.74-.65*rise(t,.24,.79);
          else if(id==='point')grip=.095+.47*attack;
          else if(id==='wave'||id==='push'||id==='clap')grip=-.048*u;
          else if(ape&&gait)grip=.054*u;
          turn('Thumb'+tag,.12*grip,-sign*.348*grip,sign*.342*grip);
          for(let k=0;k<4;k++){
            const digit=['Index','Middle','Ring','Little'][k];
            const curl=grip*(k===0&&id==='point'?.014:.84+.083*k);
            const spread=sign*(k-1.5)*(id==='wave'?.08*u:.019-.032*grip);
            turn(digit+'Base'+tag,-.61*curl,0,spread);
            turn(digit+'Tip'+tag,-.82*curl)
          }
        }
      }else{
        const haunch=open*flex('HindUpper'+tag);
        if(!quiet)shift('Gluteus'+tag,sign*.008*haunch,.004*haunch,-.01*haunch);
        for(const limb of bird?['Hind']:['Hind','Fore']){
          const bend=open*flex(limb+'Lower'+tag),upper=open*flex(limb+'Upper'+tag);
          const hind=limb==='Hind';
          if(!quiet){
            shift(limb+'Socket'+tag,sign*.009*upper,.014*upper,0);
            shift(limb+'Flexor'+tag,sign*.008*bend,.004*bend,(hind?.018:-.014)*bend);
            shift(limb+'Tendon'+tag,0,.003*upper,(hind?-.011:.009)*bend)
          }
          if(airborne||swim||id==='jump'||id==='claw'||id==='attack_melee'){
            const curl=id==='jump'?.135*spring:id==='claw'?(sign>0&&!hind?-.201*attack:0):
              id==='attack_melee'&&!bird?-.093*pulse(t,.31,.41,.511,.615):
              swim?.129*bend:.162*airbornePart-(id==='talon_dive'?.4*attack:0);
            for(let k=1;k<=3;k++)turn(limb+'Digit'+k+tag,curl*(k===2?1:.91),sign*(k-2)*.51*curl);
            turn(limb+'Hoof'+tag,.61*curl);turn(limb+'Heel'+tag,.21*curl)
          }
        }
        if(airborne){
          const beat=id==='takeoff'?2.75*t-.75:id==='touchdown'?2.85*t:2*t;
          const float=id==='glide'||id==='air_strike'||id==='talon_dive';
          for(let k=1;k<=6;k++){
            const lag=1.066+.218*k;
            const current=float?.032*sin(a-lag):(.067+.013*k)*sin(2*PI*beat-lag);
            const blade=(bird?'Feather':'WingRay')+k+tag;
            turn(blade,current*open,sign*.29*current*open,sign*.15*current*open)
          }
        }
      }
    }
    if(!upright){
      if(bird){
        if(airborne||id==='jump'||id==='look'||id==='swim')for(let k=1;k<=5;k++){
          const spread=(k-3)*(.029*s+.104*airbornePart+.149*(id==='touchdown'?attack:0));
          turn('Fan'+k,.048*open*sin(a-.114*k),-spread)
        }
      }else{
        // Residual wave after Tail and TailTip. A tail sweep peaks farther
        // down the chain than a walking counterbalance.
        const amplitude=id==='tail_wag'?.143:id==='tail_sweep'?.216:fast?.09:swim?.125:.056;
        turn('TailBend',.024*s,amplitude*.51*sin(a-.43));
        turn('TailCurve',.034*sin(a-.72),amplitude*.91*sin(a-1.32));
        turn('TailEnd',.039*sin(a-1.24),amplitude*sin(a-2.097))
      }
    }
  }
  // Constant deformations (e.g. tucked talons in hover) still matter at
  // clip joins. Encode just the endpoints, skip only the actual rest pose.
  const ends=new Float32Array([0,duration]),identity=[0,0,0,1];
  for(const tr of added.values()){
    const n=tr.path==='rotation'?4:3,values=tr.values;
    let active=false;
    for(let i=n;i<values.length;i++)if(abs(values[i]-values[i%n])>1e-8){active=true;break}
    if(active){body.push(tr);continue}
    const rest=n===4?identity:bones[tr.bone].translation;
    if(rest.every((v,k)=>abs(Math.fround(v)-values[k])<1e-8))continue;
    body.push({...tr,times:ends,values:values.slice(0,n*2)})
  }
  return {...clip,tracks:body}
}
