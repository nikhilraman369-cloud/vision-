/* =====================================================================
   WHY — the reasoning and research behind every choice in your plan
   ===================================================================== */
const REFS = {
  volume:'Schoenfeld, Ogborn & Krieger (2017). Dose-response relationship between weekly resistance training volume and increases in muscle mass. J Sports Sci 35(11):1073–1082.',
  freq:'Schoenfeld, Ogborn & Krieger (2016). Effects of resistance training frequency on measures of muscle hypertrophy: a systematic review and meta-analysis. Sports Med 46(11):1689–1697.',
  load:'Schoenfeld, Grgic, Ogborn & Krieger (2017). Strength and hypertrophy adaptations between low- vs. high-load resistance training: a systematic review and meta-analysis. J Strength Cond Res 31(12):3508–3523.',
  rest:'Schoenfeld et al. (2016). Longer interset rest periods enhance muscle strength and hypertrophy in resistance-trained men. J Strength Cond Res 30(7):1805–1812.',
  rest2:'Singer et al. (2024). Give it a rest: a systematic review with Bayesian meta-analysis on the effect of inter-set rest interval duration on muscle hypertrophy. Front Sports Act Living.',
  failure:'Refalo et al. (2023). Influence of resistance training proximity-to-failure on skeletal muscle hypertrophy: a systematic review with meta-analysis. Sports Med 53:649–665.',
  progression:'Plotkin et al. (2022). Progressive overload without progressing load? The effects of load or repetition progression on muscular adaptations. PeerJ 10:e14142.',
  tempo:'Schoenfeld, Ogborn & Krieger (2015). Effect of repetition duration during resistance training on muscle hypertrophy: a systematic review and meta-analysis. Sports Med 45(4):577–585.',
  tendon:'Bohm, Mersmann & Arampatzis (2015). Human tendon adaptation in response to mechanical loading: a systematic review and meta-analysis of exercise intervention studies on healthy adults. Sports Med Open 1:7.',
  hsr:'Kongsgaard et al. (2009). Corticosteroid injections, eccentric decline squat training and heavy slow resistance training in patellar tendinopathy. Scand J Med Sci Sports 19(6):790–802.',
  iso:'Rio et al. (2015). Isometric exercise induces analgesia and reduces inhibition in patellar tendinopathy. Br J Sports Med 49:1277–1283.',
  stretch:'Behm et al. (2016). Acute effects of muscle stretching on physical performance, range of motion, and injury incidence in healthy active individuals: a systematic review. Appl Physiol Nutr Metab 41(1):1–11.',
  overhead:'Maeo et al. (2023). Triceps brachii hypertrophy is substantially greater after elbow extension training performed in the overhead versus neutral arm position. Eur J Sport Sci 23(7):1240–1250.',
  seatedcurl:'Maeo et al. (2021). Greater hamstrings muscle hypertrophy but similar damage protection after training at long versus short muscle lengths. Med Sci Sports Exerc 53(4):825–837.'
};

/* Why each exercise is in YOUR plan (beginner, bad form history, skinny, wants size + strength + strong tendons) */
const WHY = {
  machine_chest_press:'Your first chest exercise because the machine guides the path of the bar — you can push hard on chest growth without having to balance weights, which is where beginners\' form usually breaks.',
  db_bench:'Builds the same chest as the machine but makes each arm work on its own, fixing left-right differences. It comes on Push B, after a few weeks of learning the pressing pattern on the machine.',
  incline_db_press:'The upper chest gets less work from flat pressing; a 30° incline shifts the load up and gives the "full chest" look you want.',
  db_shoulder_press:'Main builder for the front of the shoulders and triceps. Seated with back support keeps your lower back safe while you learn to press overhead.',
  db_lateral_raise:'Side shoulders are what make your frame look wider. Presses barely reach them, so they get their own sets twice a week. Light weight and higher reps (12–15) because the muscle is small.',
  pushup:'A second chest/triceps press with no equipment — and it trains your core to hold a straight body. You can scale it (incline) as you learn.',
  cable_pushdown:'Triceps are about two-thirds of your upper arm. Pushdowns load them with the elbow at your side — easy to learn and to keep strict.',
  overhead_cable_ext:'Training triceps with the arm overhead grew them about 40% more than pushdowns in a 12-week study, because it stretches the biggest (long) head. That is why you do both.',
  lat_pulldown:'The main back-width builder while you can\'t yet do pull-ups. You choose the weight exactly, so you can progress safely.',
  seated_cable_row:'Thickness for the middle of your back and better posture. The chest-up, seated position makes it hard to cheat with your lower back.',
  assisted_pullup:'Your road to real pull-ups. The machine takes off part of your body weight; every time you hit the top of the rep range FORGE lowers the help by 5 kg until you lift yourself.',
  db_row:'One arm at a time lets you pull through a longer range and fix imbalances, with the bench supporting your back.',
  face_pull:'Rear shoulders and the small muscles that keep your shoulders healthy. All the pressing you do pulls your shoulders forward — this balances it.',
  db_curl:'Direct biceps work. Pulling exercises use the biceps, but not enough to max out arm growth on their own.',
  hammer_curl:'Works the brachialis and forearm (brachioradialis) — the muscles that make the arm look thicker from the front — and builds grip.',
  goblet_squat:'The safest way to learn the squat: holding the weight in front keeps you upright and teaches depth, knees-out and a braced core before you ever touch a barbell.',
  db_rdl:'Hamstrings and glutes through a long stretch, and it teaches the hip hinge — the movement that protects your back whenever you pick anything up.',
  leg_extension:'Isolates the quads, including the front-of-thigh muscle that squats under-train. The slow lowering also loads your knee tendon safely.',
  lying_leg_curl:'Direct hamstring work at the knee — RDLs train them at the hip, curls at the knee; you need both for full hamstring growth.',
  standing_calf_raise:'Calves only grow with direct work. The pause in the deep stretch removes the bounce from the Achilles tendon, so the muscle (and tendon) do the work.',
  leg_press:'Heavy quad and glute work with your back supported — lets you push hard on your legs without the balance and back demands of barbell squats.',
  hip_thrust:'Loads the glutes harder at the top of the movement than squats do, and is easy to learn safely.',
  split_squat:'One leg at a time: builds quads and glutes, fixes left-right differences and balance, with very little back load.',
  seated_leg_curl:'In a study, the seated leg curl (hips bent, hamstrings stretched) grew the hamstrings more than the lying version — so Legs B uses the seated one.',
  seated_calf_raise:'With the knee bent, the soleus (the deeper calf muscle) does most of the work — the standing raise can\'t reach it well.',
  hanging_knee_raise:'Abs and grip on your pull-up bar. Strong abs let you brace properly on squats and presses.',
  plank:'Teaches bracing — holding your trunk stiff — which is what keeps your back safe on every heavy lift.',
  wrist_curl:'Builds the forearm and the tendons on the inside of the elbow, which take a lot of stress from curls and pulling.',
  farmers_carry:'Heavy holds build grip and load the finger, wrist and elbow tendons — weak grip is often what limits pulling exercises for skinny beginners.',
  dead_hang:'Grip strength and shoulder/elbow tendons on your home bar, and the first milestone toward a pull-up.',
  scap_pull:'Teaches you to move your shoulder blades — the very first part of a pull-up and of every row. Most beginners skip this and pull with their arms only.',
  wall_sit:'Isometric (holding) work at 30–45 s is a proven way to load the knee tendon with little soreness.',
  sl_calf_raise:'Slow single-leg lowering is the classic exercise for a strong Achilles tendon.',
  reverse_wrist_curl:'Strengthens the tendons on the outside of the elbow (the "tennis elbow" area), balancing the wrist curls.',
  tib_raise:'Strengthens the shin muscle and ankle tendons — balances all the calf work and protects your shins.',
  arm_circles:'Raises shoulder temperature and blood flow before pressing and pulling. Dynamic warm-ups improve performance; long static stretches before lifting can reduce it.',
  leg_swings:'Moves the hips through full range before squats and hinges — dynamic, not static, for the same reason.',
  cat_cow:'Mobilises the spine gently before you load it.',
  bw_squat:'Practises the squat pattern with no load, every day — repetition is how you fix form.',
  ext_rotation:'Strengthens the rotator cuff — the small muscles that keep your shoulder joint centred during presses.',
  glute_bridge:'Wakes up the glutes with no equipment.'
};
const SESSION_WHY = {
  DH:'Every day, at home, before anything else. First 4 moves are a dynamic warm-up (raises temperature, prepares joints). The rest is low-dose tendon and grip work: isometric holds (30–45 s) and slow lowering. Keep it EASY on gym days — stop 2–3 reps or ~10 s before your limit. Heavy, slow lifting in Part B is what strengthens tendons most; Part A adds daily practice and prepares your joints.',
  GA:'Squat pattern (goblet squat) and hinge pattern (RDL) first while you are fresh, then quad and hamstring isolation, then calves and core. Big lifts first = best form and best progress where it matters most.',
  GB:'Same muscles as Legs A, different exercises: leg press for heavy quads with back support, hip thrust for glutes, split squats for each leg on its own, and the seated curl for the stretched hamstring. Variety covers every part of each muscle.',
  LA:'Vertical pull (pulldown) and horizontal pull (row) for back width and thickness, face pulls for shoulder health, then biceps. Dead hangs at the end train grip and tendons.',
  LB:'Assisted pull-ups (your road to real pull-ups), single-arm rows, extra pulldowns, then arms, forearms and loaded carries for grip — the "weak link" in most skinny beginners\' pulling.',
  PA:'Machine chest press first (guided, so you can push hard safely), then overhead press, upper chest, side shoulders and triceps — both the pushdown and the overhead version.',
  PB:'Free-weight chest (dumbbell bench), overhead press again, push-ups, side shoulders, and more overhead triceps work (the version that grows the triceps most).',
  MVW:'For bad days. Doing 15 minutes keeps the habit alive — consistency over weeks matters more than any single session.'
};
/* which muscles each exercise mainly trains (1 = main target, 0.5 = strong helper) — used for the weekly set count */
const MUSCLE_MAP = {
  machine_chest_press:{Chest:1, Triceps:0.5}, db_bench:{Chest:1, Triceps:0.5}, incline_db_press:{Chest:1, Triceps:0.5}, pushup:{Chest:1, Triceps:0.5},
  db_shoulder_press:{'Front shoulders':1, Triceps:0.5}, db_lateral_raise:{'Side shoulders':1}, face_pull:{'Rear shoulders':1},
  cable_pushdown:{Triceps:1}, overhead_cable_ext:{Triceps:1},
  lat_pulldown:{Back:1, Biceps:0.5}, seated_cable_row:{Back:1, Biceps:0.5, 'Rear shoulders':0.5}, assisted_pullup:{Back:1, Biceps:0.5}, db_row:{Back:1, Biceps:0.5},
  db_curl:{Biceps:1}, hammer_curl:{Biceps:1, Forearms:0.5}, wrist_curl:{Forearms:1}, farmers_carry:{Forearms:1},
  goblet_squat:{Quads:1, Glutes:0.5}, leg_press:{Quads:1, Glutes:0.5}, split_squat:{Quads:1, Glutes:0.5}, leg_extension:{Quads:1},
  db_rdl:{Hamstrings:1, Glutes:0.5}, lying_leg_curl:{Hamstrings:1}, seated_leg_curl:{Hamstrings:1}, hip_thrust:{Glutes:1, Hamstrings:0.5},
  standing_calf_raise:{Calves:1}, seated_calf_raise:{Calves:1}, plank:{Core:1}, hanging_knee_raise:{Core:1}
};
const SCIENCE = [
  {t:'Every muscle twice a week', d:'Push/Pull/Legs twice a week hits each muscle 2× weekly. Training a muscle at least twice a week builds more muscle than once a week.', r:['freq']},
  {t:'10–20 hard sets per muscle per week', d:'More weekly sets build more muscle, up to roughly 10–20 sets for most people. As a beginner you start at the lower-middle of that range — enough to grow, little enough to recover and learn form. See the table below for your actual numbers.', r:['volume']},
  {t:'8–12 reps for big lifts, 12–15 for small ones', d:'Muscle grows similarly with light or heavy weights if sets are hard. Moderate reps are chosen for you because they let you practise good form with weights that are not risky. Small muscles (side shoulders, calves) get higher reps because heavy weights on them pull form apart.', r:['load']},
  {t:'Stop 1–3 reps before failure', d:'Sets taken close to failure build muscle; going to total failure adds little and wrecks form. The work timer and the "last 2 reps should be hard" cue keep you in the right zone.', r:['failure']},
  {t:'Rest 2–3 min on big lifts, 60–90 s on small ones', d:'Longer rest on compound lifts lets you keep the weight and reps up, which builds more muscle than short rests. Small isolation exercises recover faster.', r:['rest', 'rest2']},
  {t:'Double progression', d:'Add reps each session at the same weight; when every set reaches the top of the range, add weight and start at the bottom again. Adding reps or load both work — this method does both, safely.', r:['progression']},
  {t:'Slow, controlled reps (≈3 s down)', d:'Rep speed between about 0.5 and 8 seconds builds muscle about equally — so FORGE uses a slow, controlled lowering because it makes your form easier to fix and is kinder to joints. That is also why the work timer is reps × 4 s.', r:['tempo']},
  {t:'Strong tendons need heavy, slow loading', d:'Tendons get stiffer and stronger mainly from high loads and sustained contractions (≈3 s). Heavy-slow lifting (Part B) is the main tendon builder; isometric holds (Part A) add low-fatigue tendon loading.', r:['tendon', 'hsr', 'iso']},
  {t:'Dynamic warm-up, not long stretches', d:'Short dynamic warm-ups prepare you to lift; long static stretching right before lifting can slightly reduce performance. Part A starts with dynamic moves for that reason.', r:['stretch']},
  {t:'Specific exercise choices', d:'Overhead triceps work grew the triceps about 40% more than pushdowns, and seated leg curls grew the hamstrings more than lying curls — so both are in your plan.', r:['overhead', 'seatedcurl']}
];
function weeklyVolume() {
  const out = {};
  for (const id of Object.values(S.program.schedule).filter(Boolean)) for (const it of S.program.templates[id]?.items || []) for (const [m, w] of Object.entries(MUSCLE_MAP[it.ex] || {})) out[m] = (out[m] || 0) + it.sets * w;
  return out;
}
