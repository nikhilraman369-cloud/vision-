
/* =====================================================================
   LAST RIDE — your program (locked in; only the week order can change)
   rest = seconds between sets.  spr = seconds per rep for the work timer
   (gym default: 3 s down + 1 s up = 4 s).  sides = 2 → done on each side.
   Muscle: Schoenfeld 2016/2017 (2×/week, ~10 hard sets per muscle per week,
   8–15 reps, 1–3 reps before failure). Rest is capped at 60 s by choice —
   studies found longer rest gives a little more growth on big lifts
   (Schoenfeld 2016, Singer 2024), so sets stay at the same count. Tendons: heavy, slow or held loads of ~3 s per rep,
   3×/week per tendon (Bohm 2015, Arampatzis 2007, Kongsgaard 2009).
   ===================================================================== */
const START_DATE = '2026-12-05';

/* Two tendon exercises that are not in the main library (same machines, held heavy) */
Object.assign(EX, {
  iso_leg_ext:{n:'Leg Extension Holds', aka:'Heavy isometric leg extension', t:'w', cat:'ten', g:'Knee tendon', m:['Knee tendon (patellar)', 'Quads'], eq:['leg_ext'], where:'gym',
    tempo:'3 s hold at the top · 3 s down and rest', start:20, inc:2.5, unit:'holds',
    setup:['Same machine and seat set-up as the leg extension.', 'Put the pin HEAVIER than your normal leg extension weight — about 1.5×. The app adjusts it after each set.'],
    steps:['Kick up until your legs are almost straight.', 'HOLD there for 3 seconds — squeeze the front of your thighs hard.', 'Lower slowly and let the weight rest for 3 seconds.', 'That is one hold. 5 holds in a row is one set.'],
    cues:['Heavy: about 8 out of 10 effort', 'Hold 3 s up · 3 s down, five times', 'A dull knee ache up to 3/10 is fine — sharp pain means stop'],
    mis:[['Weight too light, so it feels easy.', 'It should be hard to hold by the 5th hold. Tap "Too easy" and the app adds weight.'], ['Locking the knee straight and hanging on the joint.', 'Stop just short of straight and keep the thigh squeezing.'], ['Dropping the weight down fast.', 'Lower it under control, then rest 3 s.']],
    alts:['wall_sit'], v:EX.leg_extension.v},
  iso_calf:{n:'Calf Raise Holds', aka:'Heavy isometric calf raise', t:'w', cat:'ten', g:'Achilles tendon', m:['Achilles tendon', 'Calves'], eq:['calf_stand'], where:'gym',
    tempo:'3 s hold at the top · 3 s down and rest', start:30, inc:5, unit:'holds',
    setup:['Same set-up as the standing calf raise: balls of the feet on the edge, heels free.', 'Use MORE weight than your normal calf raise sets. The app adjusts it after each set.'],
    steps:['Rise up onto your toes as high as you can.', 'HOLD at the top for 3 seconds.', 'Lower slowly to flat and rest 3 seconds.', 'That is one hold. 5 holds in a row is one set.'],
    cues:['Heavy: about 8 out of 10 effort', 'Hold high on your toes for 3 s', 'A dull ache in the Achilles up to 3/10 is fine — sharp pain means stop'],
    mis:[['Bouncing instead of holding.', 'Freeze at the top for a full 3 seconds.'], ['Rolling onto the outside of the foot.', 'Push through the big toe.'], ['Too light.', 'Tap "Too easy" and the app adds weight.']],
    alts:['sl_calf_raise'], v:EX.standing_calf_raise.v}
});
Object.assign(WHY, {
  iso_leg_ext:'Tendons get stronger from heavy loads held for about 3 seconds at a time. This is the same 5 × 3-second pattern that made tendons stiffer in the main studies (Arampatzis 2007), done for your knee.',
  iso_calf:'The exact pattern from the Achilles tendon study (Arampatzis 2007): heavy 3-second holds, 5 in a row, 4 sets. High load is what makes the tendon adapt — light raises did not.'
});
Object.assign(REFS, {
  arampatzis:'Arampatzis, Karamanidis & Albracht (2007). Adaptational responses of the human Achilles tendon by modulation of the applied cyclic strain magnitude. J Exp Biol 210:2743–2753.',
  magnusson:'Magnusson, Langberg & Kjaer (2010). The pathogenesis of tendinopathy: balancing the response to loading. Nat Rev Rheumatol 6:262–268.',
  rir:'Helms, Cronin, Storey & Zourdos (2016). Application of the repetitions in reserve-based rating of perceived exertion scale for resistance training. Strength Cond J 38(4):42–49.',
  warmup:'Abad et al. (2011). Combination of general and specific warm-ups improves leg-press one repetition maximum compared with specific warm-up in trained individuals. J Strength Cond Res 25(8):2242–2245.',
  painmodel:'Silbernagel et al. (2007). Continued sports activity, using a pain-monitoring model, during rehabilitation in patients with Achilles tendinopathy. Am J Sports Med 35(6):897–906.'
});

const SPR = {arm_circles:0, leg_swings:1.5, cat_cow:4, bw_squat:3, scap_pull:3, tib_raise:2, sl_calf_raise:5,
  standing_calf_raise:5, seated_calf_raise:6, pushup:3, db_lateral_raise:4, split_squat:4, db_row:4,
  wrist_curl:6, reverse_wrist_curl:6, iso_leg_ext:6, iso_calf:6};
const SIDES = {leg_swings:2, sl_calf_raise:2, split_squat:2, db_row:2};
/* Slow-tempo lines shown when an item is done heavy and slow for the tendons */
const SLOW = '3 s up · 3 s down — slow and heavy';

const WARMUP = [
  {ex:'arm_circles', sets:1, lo:30, hi:30, rest:10}, {ex:'leg_swings', sets:1, lo:10, hi:10, rest:10}, {ex:'cat_cow', sets:1, lo:8, hi:8, rest:10},
  {ex:'bw_squat', sets:1, lo:12, hi:12, rest:10}, {ex:'scap_pull', sets:1, lo:10, hi:10, rest:10}, {ex:'tib_raise', sets:1, lo:15, hi:15, rest:10},
  {ex:'plank', sets:1, lo:30, hi:45, rest:10}];
const T = {
  A:{id:'A', part:'A', name:'Warm-up', where:'Home', why:'Wakes up every joint and practises your squat and shoulder-blade movement. It flows like a circuit, so only 10 s between moves — a warm-up needs no recovery.', items:WARMUP},
  AU:{id:'AU', part:'A', name:'Warm-up + Arm Tendons', where:'Home', why:'The warm-up, then heavy hangs on your bar for the finger, wrist and elbow tendons. Tendons only adapt to HARD holds: the last 5 seconds of each set should be tough (8/10).', items:[...WARMUP,
    {ex:'dead_hang', sets:4, lo:20, hi:40, rest:60}, {ex:'flexed_arm_hang', sets:3, lo:10, hi:20, rest:60}]},
  AL:{id:'AL', part:'A', name:'Warm-up + Leg Tendons', where:'Home', why:'The warm-up, then slow single-leg calf raises for the Achilles and a long wall sit for the knee tendon. Hard effort (8/10) — that is what makes tendons adapt.', items:[...WARMUP,
    {ex:'sl_calf_raise', sets:3, lo:8, hi:12, rest:60}, {ex:'wall_sit', sets:4, lo:30, hi:45, rest:60}]},
  GA:{id:'GA', part:'B', name:'Legs A', where:'Gym', why:'Squat and hinge first while you are fresh, then quads and hamstrings. Ends with heavy holds for the knee and Achilles tendons.', items:[
    {ex:'goblet_squat', sets:3, lo:8, hi:12, rest:120}, {ex:'db_rdl', sets:3, lo:8, hi:12, rest:120}, {ex:'leg_extension', sets:3, lo:12, hi:15, rest:75},
    {ex:'lying_leg_curl', sets:3, lo:10, hi:15, rest:75}, {ex:'iso_leg_ext', sets:4, lo:5, hi:5, rest:60}, {ex:'iso_calf', sets:4, lo:5, hi:5, rest:60}]},
  LA:{id:'LA', part:'B', name:'Pull A', where:'Gym', why:'Back width (pulldown) and thickness (row), shoulder health (face pull), biceps, then slow heavy wrist curls for the elbow tendons.', items:[
    {ex:'lat_pulldown', sets:3, lo:8, hi:12, rest:120}, {ex:'seated_cable_row', sets:3, lo:10, hi:12, rest:120}, {ex:'face_pull', sets:3, lo:12, hi:15, rest:60},
    {ex:'db_curl', sets:3, lo:10, hi:12, rest:60}, {ex:'hammer_curl', sets:2, lo:10, hi:12, rest:60},
    {ex:'wrist_curl', sets:2, lo:8, hi:12, rest:60, tempo:SLOW}, {ex:'reverse_wrist_curl', sets:2, lo:8, hi:12, rest:60, tempo:SLOW}]},
  PA:{id:'PA', part:'B', name:'Push A', where:'Gym', why:'Guided chest press first, then shoulders, upper chest, side shoulders and triceps.', items:[
    {ex:'machine_chest_press', sets:3, lo:8, hi:12, rest:120}, {ex:'db_shoulder_press', sets:3, lo:8, hi:12, rest:120}, {ex:'incline_db_press', sets:3, lo:8, hi:12, rest:120},
    {ex:'db_lateral_raise', sets:3, lo:12, hi:15, rest:60}, {ex:'cable_pushdown', sets:3, lo:10, hi:12, rest:60}, {ex:'overhead_cable_ext', sets:2, lo:10, hi:12, rest:60}]},
  GB:{id:'GB', part:'B', name:'Legs B', where:'Gym', why:'Same muscles as Legs A with different exercises. Calves done slow and heavy for the Achilles, then heavy holds for the knee tendon.', items:[
    {ex:'leg_press', sets:3, lo:10, hi:12, rest:120}, {ex:'hip_thrust', sets:3, lo:8, hi:12, rest:120}, {ex:'split_squat', sets:2, lo:8, hi:10, rest:90},
    {ex:'seated_leg_curl', sets:3, lo:10, hi:15, rest:75}, {ex:'seated_calf_raise', sets:3, lo:8, hi:12, rest:75, tempo:SLOW}, {ex:'iso_leg_ext', sets:4, lo:5, hi:5, rest:60}]},
  LB:{id:'LB', part:'B', name:'Pull B', where:'Gym', why:'Assisted pull-ups (your road to a real pull-up), rows, arms, then grip and elbow tendons: heavy carries and slow wrist curls.', items:[
    {ex:'assisted_pullup', sets:3, lo:6, hi:10, rest:120}, {ex:'db_row', sets:3, lo:8, hi:12, rest:90}, {ex:'lat_pulldown', sets:2, lo:10, hi:12, rest:90},
    {ex:'face_pull', sets:2, lo:12, hi:15, rest:60}, {ex:'hammer_curl', sets:2, lo:10, hi:12, rest:60}, {ex:'farmers_carry', sets:2, lo:30, hi:40, rest:75},
    {ex:'wrist_curl', sets:2, lo:8, hi:12, rest:60, tempo:SLOW}, {ex:'reverse_wrist_curl', sets:2, lo:8, hi:12, rest:60, tempo:SLOW}]},
  PB:{id:'PB', part:'B', name:'Push B', where:'Gym', why:'Free-weight chest, shoulders again, push-ups, side shoulders and overhead triceps.', items:[
    {ex:'db_bench', sets:3, lo:8, hi:12, rest:120}, {ex:'db_shoulder_press', sets:3, lo:10, hi:12, rest:120}, {ex:'pushup', sets:2, lo:6, hi:15, rest:90},
    {ex:'db_lateral_raise', sets:3, lo:12, hi:15, rest:60}, {ex:'overhead_cable_ext', sets:3, lo:10, hi:12, rest:60}, {ex:'cable_pushdown', sets:2, lo:12, hi:15, rest:60}]}
};
/* Rest is capped at 60 s (your choice). Big lifts are marked so they still get warm-up sets. */
Object.values(T).forEach(t => t.items.forEach(it => { it.big = it.rest >= 120; it.rest = Math.min(60, it.rest); }));
const DEFAULT_WEEK = {0:null, 1:'GA', 2:'LA', 3:'PA', 4:'GB', 5:'LB', 6:'PB'};
const GYM_IDS = ['GA', 'LA', 'PA', 'GB', 'LB', 'PB'];
/* Which home tendon block goes with which gym day, so every tendon is loaded hard 3× a week:
   knee + Achilles: Legs A, Legs B, and at home on the Push B day.
   fingers, wrists, elbows: Pull A, Pull B, and at home on the Legs A day. */
const HOME_TENDON = {GA:'AU', PB:'AL'};
/* Minimum weight for warm-up sets (e.g. the empty barbell) */
const MIN_W = {hip_thrust:20};

/* A short "know before you go" guide — read once, removes the unknowns */
const GYM_BASICS = [
  ['What to bring', 'Water bottle, small towel, headphones, your phone with this app. Gym shoes with flat soles. That is all.'],
  ['When you walk in', 'Nobody is watching you — everyone is busy with their own workout. Open this app, press Start on Part B, and follow the screen.'],
  ['Finding a machine', 'Every exercise in the app has a description of the machine and a video. If you cannot find it, ask the staff: "Where is the lat pulldown?" They answer this all day.'],
  ['Weight stacks', 'The number on each plate is the weight. Push the pin fully into the plate under the number you want. The app tells you the number.'],
  ['Dumbbells', 'The number on a dumbbell is the weight of ONE dumbbell. When the app says "10 kg each hand", pick up two 10 kg dumbbells.'],
  ['Machine taken?', 'Ask "How many sets do you have left?" — usually 1 or 2, so wait. Or tap "Machine taken?" in the app and it gives you a swap with its own video.'],
  ['Sharing', 'Wipe the seat or bench with your towel after you use it, and put dumbbells back where you got them. That is the whole etiquette.'],
  ['How hard', 'The last 2 reps of every set should be hard but still clean. After each set the app asks how it felt and fixes the weight for you.'],
  ['Pain', 'Muscle burn and soreness the next day are normal. Sharp or stabbing pain in a joint is not — stop that exercise, tap the ⋯ menu and skip it.'],
  ['If you miss a day', 'Nothing breaks. Open the app the next day and do what it shows. One missed day changes nothing; quitting changes everything.']
];
