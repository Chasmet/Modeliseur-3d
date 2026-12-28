export const fauna={
 rabbit:['Lapin','Petits bonds, oreilles et fuite','hop'],
 otter:['Loutre','Glissade, plongeon et nage','slide'],
 frog:['Grenouille','Bonds, brasse et sortie de l’eau','hop'],
 squirrel:['Écureuil','Grimpe, bonds et équilibre','climb'],
 giraffe:['Girafe','Longues foulées et encolure','walk'],
 snake:['Serpent','Reptation et virages en courbe','slither'],
 lizard:['Lézard','Ramper et grimper','crawl'],
 crab:['Crabe','Pas de côté et pinces','sidestep']
};
export const wild=p=>Object.hasOwnProperty.call(fauna,p);
export const specialBody=p=>p==='snake'||p==='crab';
export const namesBySpecies={
 rabbit:'lapin lapereau bunny rabbit lievre hare',otter:'loutre otter',frog:'grenouille frog crapaud toad',
 squirrel:'ecureuil squirrel',giraffe:'girafe giraffe',snake:'serpent snake cobra python vipere',lizard:'lezard lizard gecko',crab:'crabe crab'
};
