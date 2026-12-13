import {Color} from 'three';
import {staticMesh} from './marine-demo.js';

// Metres, facing +Z. This point is on the saddle, not the top of the pommel.
export const horseSeat=Object.freeze([0,1.57,-.05]);

export function horseDemo(){
  const p=[],ix=[],rgb=[];
  const bay=0xbd5730,honey=0xdb7440,red=0x9a3d28,shade=0x672b27;
  const mane=0x30222d,lock=0x4c2b31,hoof=0x231e29,bone=0xffeed1;
  const hide=0x53281e,leather=0x884022,gold=0xf7b752,blue=0x07636b,jade=0x26c0b9;
  const vertex=(point,color)=>{
    p.push(...point);const {r,g,b}=new Color(color);rgb.push(r,g,b)
  };
  // Sections normal to each principal axis. Vary both the radii and
  // section centres to keep a continuous silhouette through the knees.
  function loft(axis,col,n,rows){
    const base=p.length/3,forward=rows[rows.length-1][axis]>rows[0][axis];
    const tri=(a,b,c)=>forward?ix.push(a,b,c):ix.push(a,c,b);
    for(const [x,y,z,w,h,color=col] of rows){
      for(let j=0;j<n;j++){
        const a=2*Math.PI*j/n,point=[x,y,z];
        point[(axis+1)%3]+=w*Math.cos(a);
        point[(axis+2)%3]+=h*Math.sin(a);
        vertex(point,color)
      }
    }
    const last=p.length/3-n;
    for(let i=base;i<last;i+=n)for(let j=0;j<n;j++){
      const a=i+j,b=i+(j+1)%n;
      tri(a,b,a+n);tri(b,b+n,a+n)
    }
    for(let j=1;j<n-1;j++){tri(base,base+j+1,base+j);tri(last,last+j,last+j+1)}
  }
  function oval(c,x,y,z,w,h,d){
    loft(2,c,9,[-.98,-.7,0,.7,.98].map(t=>[x,y,z+t*d,w*Math.sqrt(1-t*t),h*Math.sqrt(1-t*t)]))
  }
  const along=(col,...rows)=>loft(2,col,12,rows);
  const up=(col,...rows)=>loft(1,col,10,rows);

  // Barrel, croup and neck.
  along(bay,[0,1.19,-.98,.095,.15,red],[0,1.16,-.87,.275,.293],[0,1.16,-.64,.343,.383],
    [0,1.144,-.41,.331,.364],[0,1.104,-.125,.324,.361],[0,1.103,.152,.337,.385],
    [0,1.146,.422,.345,.39],[0,1.19,.603,.315,.387],[0,1.22,.813,.256,.298],[0,1.29,.89,.103,.154]);
  up(bay,[0,1.12,.58,.245,.242],[0,1.34,.604,.293,.277],[0,1.54,.694,.257,.219],
    [0,1.727,.766,.192,.172,honey],[0,1.914,.814,.173,.154],[0,2.025,.87,.099,.098]);
  // Forelock, mane and a fanned tail with overlaid locks.
  up(mane,[0,1.48,.411,.069,.112],[0,1.657,.482,.093,.13],[0,1.911,.647,.114,.131],
    [0,2.071,.81,.132,.113],[0,2.08,.891,.073,.06]);
  for(let i=0;i<6;i++){
    const t=i/5;
    along(i%2?mane:lock,[.047,1.596+.406*t,.558+.228*t,.108,.083],
      [.085,1.565+.466*t,.399+.226*t,.065,.09],
      [.094,1.493+.467*t,.299+.212*t,.009,.012])
  }
  for(const s of [-1,0,1]){
    along(s===0?mane:lock,[0,1.32,-.824,.085,.081],[s*.036,1.28,-1.005,.074,.11],
      [s*.051,1.07,-1.119,.093,.176],[s*.062,.801,-1.216,.099,.152],
      [s*.070,.632,-1.361,.07,.095],[s*.084,.584+.065*s,-1.476-.059*s,.012,.021])
  }
  // Cheeks, tapering muzzle and white blaze.
  along(bay,[0,1.89,.731,.117,.127],[0,1.89,.897,.201,.226],[0,1.886,1.029,.174,.198],
    [0,1.813,1.167,.137,.157,honey],[0,1.704,1.326,.115,.118,shade],[0,1.687,1.386,.088,.084,shade]);
  along(shade,[0,1.669,1.247,.107,.081],[0,1.676,1.334,.129,.101],
    [0,1.65,1.453,.098,.077],[0,1.633,1.478,.065,.055]);
  along(mane,[0,1.595,1.314,.095,.011],[0,1.606,1.419,.094,.009],[0,1.607,1.472,.05,.009]);
  along(bone,[0,2.099,.963,.052,.022],[0,2.061,1.075,.076,.023],
    [0,1.954,1.192,.042,.032],[0,1.812,1.335,.028,.021],[0,1.755,1.406,.041,.016]);
  along(mane,[0,2.061,.841,.096,.063],[-.012,2.099,.967,.105,.051],[-.064,2.024,1.104,.043,.023],
    [-.096,1.96,1.149,.004,.008]);
  for(const s of [-1,1]){
    up(bay,[s*.101,2.004,.911,.066,.071],[s*.133,2.132,.88,.054,.062],
      [s*.163,2.238,.833,.019,.032,shade],[s*.166,2.265,.82,.004,.005,mane]);
    up(0xf39b86,[s*.116,2.077,.962,.008,.024],[s*.135,2.14,.93,.01,.036],[s*.161,2.221,.875,.006,.008]);
    oval(shade,s*.154,1.93,1.082,.054,.051,.061);
    oval(hoof,s*.165,1.934,1.094,.045,.045,.053);
    oval(0xfffaf0,s*.197,1.947,1.123,.013,.013,.013);
    oval(hoof,s*.091,1.684,1.429,.019,.026,.032);
    // Headstall, gilt buckle and reins swept back towards the rider.
    loft(1,hide,6,[[s*.116,1.719,1.318,.015,.013],[s*.159,1.804,1.093,.022,.018],
      [s*.204,1.883,.95,.021,.015],[s*.114,2.045,.83,.021,.012]]);
    loft(0,hide,6,[[0,1.915,1.234,.016,.026],[s*.092,1.88,1.223,.022,.023],[s*.141,1.792,1.225,.042,.018]]);
    oval(gold,s*.158,1.796,1.226,.022,.043,.041);
    loft(2,hide,6,[[s*.151,1.81,1.207,.011,.011],[s*.219,1.69,.872,.014,.014],
      [s*.239,1.693,.617,.013,.013],[s*.147,1.854,.292,.012,.012]]);
    // Distinct foreleg, hock and fetlock profiles. The hoof is a separate
    // shell so the automatic rig can lock it flat during each stance.
    for(const front of [false,true]){
      const x=s*.208,z=front?.586:-.628;
      const sock=front===(s===1)?bone:lock;
      up(bay,[x,.075,z,.067,.067,sock],[x,.183,z-.047,.062,.058,sock],
        [x,.231,z-.054,.069,.068,sock],[x,.37,z-.047,.051,.051,sock],
        [x,.412,z-.043,.052,.05,shade],[x,.605,z+(front?-.038:-.105),.069,.065,shade],
        [x,.696,z+(front?-.04:-.089),.078,.07,red],[x,.854,z+(front?-.076:.025),.113,.094],
        [x,.999,z+(front?-.042:.045),.172,.127],[x,1.193,z,.185,.135],
        [x,1.339,z,.155,.095],[x,1.424,z,.059,.038]);
      up(hoof,[x,0,z+.023,.113,.087],[x,.038,z+.022,.115,.089],[x,.112,z-.007,.084,.074],[x,.136,z-.016,.071,.064,lock])
    }
    // Saddle blanket follows the outer curve of the ribs.
    loft(1,blue,8,[[s*.314,1.008,-.064,.311,.037,gold],[s*.323,1.051,-.064,.324,.033,gold],
      [s*.336,1.067,-.064,.328,.032],[s*.33,1.197,-.064,.334,.049],[s*.282,1.345,-.064,.365,.059],
      [s*.168,1.476,-.064,.374,.071],[s*.073,1.504,-.064,.361,.068]]);
    oval(jade,s*.373,1.183,-.212,.015,.088,.088);oval(gold,s*.386,1.183,-.212,.017,.041,.045);
    up(hide,[s*.162,.796,.111,.058,.021],[s*.311,.871,.111,.058,.024],
      [s*.366,1.05,.111,.061,.019],[s*.38,1.205,.115,.061,.019],[s*.196,1.471,.129,.067,.032]);
    oval(gold,s*.399,1.159,.115,.009,.027,.049)
  }
  along(hide,[0,1.424,-.437,.121,.061],[0,1.488,-.333,.264,.098],
    [0,1.462,-.064,.209,.081],[0,1.459,.185,.193,.094],[0,1.459,.308,.112,.064]);
  along(leather,[0,1.566,-.341,.225,.064],[0,1.562,-.252,.209,.049],[0,1.535,-.05,.181,.035],
    [0,1.544,.121,.167,.041],[0,1.579,.199,.15,.043],[0,1.55,.222,.098,.039]);
  return staticMesh(p,ix,rgb)
}
