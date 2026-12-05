
/* =====================================================================
   THE LAST RIDE — your program (locked in; only the week order can change)
   rest = seconds between sets.  spr = seconds per rep for the work timer
   (gym: 3 s down + 1 s up = 4 s).  sides = 2 → done on each side.
   Rest research: Schoenfeld 2016 (2–3 min beats 1 min on big lifts),
   Singer 2024 (beyond ~60–90 s, extra rest adds little for growth).
   Warm-ups need no rest — Part A flows like a circuit.
   ===================================================================== */
const START_DATE = '2026-12-05';
const SPR = {arm_circles:0, leg_swings:1.5, cat_cow:4, bw_squat:3, scap_pull:3, sl_calf_raise:5, wrist_curl:2.5, reverse_wrist_curl:2.5, tib_raise:2,
  standing_calf_raise:5, seated_calf_raise:5, pushup:3, hanging_knee_raise:3, db_lateral_raise:4, split_squat:4, db_row:4};
const SIDES = {leg_swings:2, sl_calf_raise:2, split_squat:2, db_row:2};
const T = {
  A:{id:'A', part:'A', name:'Warm-up + Tendons', where:'Home', why:'Warms up your joints (no rest needed — it flows like a circuit), then short tendon holds and slow lowering. Keep it easy: stop well before your limit.', items:[
    {ex:'arm_circles', sets:1, lo:30, hi:30, rest:10}, {ex:'leg_swings', sets:1, lo:10, hi:12, rest:10}, {ex:'cat_cow', sets:1, lo:8, hi:8, rest:10}, {ex:'bw_squat', sets:1, lo:12, hi:15, rest:10},
    {ex:'scap_pull', sets:2, lo:8, hi:10, rest:20}, {ex:'dead_hang', sets:2, lo:20, hi:40, rest:30}, {ex:'wall_sit', sets:2, lo:30, hi:45, rest:30}, {ex:'sl_calf_raise', sets:1, lo:8, hi:12, rest:15},
    {ex:'wrist_curl', sets:1, lo:15, hi:20, rest:10}, {ex:'reverse_wrist_curl', sets:1, lo:15, hi:20, rest:10}, {ex:'tib_raise', sets:1, lo:15, hi:20, rest:10}]},
  GA:{id:'GA', part:'B', name:'Legs A', where:'Gym', why:'Squat and hinge first while you are fresh, then quads, hamstrings, calves and core.', items:[
    {ex:'goblet_squat', sets:3, lo:8, hi:12, rest:120}, {ex:'db_rdl', sets:3, lo:8, hi:12, rest:120}, {ex:'leg_extension', sets:3, lo:12, hi:15, rest:75},
    {ex:'lying_leg_curl', sets:3, lo:10, hi:15, rest:75}, {ex:'standing_calf_raise', sets:3, lo:12, hi:15, rest:60}, {ex:'plank', sets:2, lo:30, hi:45, rest:45}]},
  LA:{id:'LA', part:'B', name:'Pull A', where:'Gym', why:'Back width (pulldown) and thickness (row), shoulder health (face pull), then biceps.', items:[
    {ex:'lat_pulldown', sets:3, lo:8, hi:12, rest:120}, {ex:'seated_cable_row', sets:3, lo:10, hi:12, rest:120}, {ex:'face_pull', sets:3, lo:12, hi:15, rest:60},
    {ex:'db_curl', sets:3, lo:10, hi:12, rest:60}, {ex:'hammer_curl', sets:2, lo:10, hi:12, rest:60}]},
  PA:{id:'PA', part:'B', name:'Push A', where:'Gym', why:'Guided chest press first, then shoulders, upper chest, side shoulders and triceps.', items:[
    {ex:'machine_chest_press', sets:3, lo:8, hi:12, rest:120}, {ex:'db_shoulder_press', sets:3, lo:8, hi:12, rest:120}, {ex:'incline_db_press', sets:3, lo:8, hi:12, rest:120},
    {ex:'db_lateral_raise', sets:3, lo:12, hi:15, rest:60}, {ex:'cable_pushdown', sets:3, lo:10, hi:12, rest:60}, {ex:'overhead_cable_ext', sets:2, lo:10, hi:12, rest:60}]},
  GB:{id:'GB', part:'B', name:'Legs B', where:'Gym', why:'Same muscles as Legs A with different exercises, so every part of each muscle gets worked.', items:[
    {ex:'leg_press', sets:3, lo:10, hi:12, rest:120}, {ex:'hip_thrust', sets:3, lo:8, hi:12, rest:120}, {ex:'split_squat', sets:2, lo:8, hi:10, rest:90},
    {ex:'seated_leg_curl', sets:3, lo:10, hi:15, rest:75}, {ex:'seated_calf_raise', sets:3, lo:12, hi:15, rest:60}, {ex:'hanging_knee_raise', sets:3, lo:8, hi:12, rest:60}]},
  LB:{id:'LB', part:'B', name:'Pull B', where:'Gym', why:'Assisted pull-ups (your road to a real pull-up), rows, then arms and grip.', items:[
    {ex:'assisted_pullup', sets:3, lo:6, hi:10, rest:120}, {ex:'db_row', sets:3, lo:8, hi:12, rest:90}, {ex:'lat_pulldown', sets:2, lo:10, hi:12, rest:90},
    {ex:'face_pull', sets:2, lo:12, hi:15, rest:60}, {ex:'hammer_curl', sets:3, lo:10, hi:12, rest:60}, {ex:'farmers_carry', sets:2, lo:30, hi:40, rest:75}]},
  PB:{id:'PB', part:'B', name:'Push B', where:'Gym', why:'Free-weight chest, shoulders again, push-ups, side shoulders and overhead triceps.', items:[
    {ex:'db_bench', sets:3, lo:8, hi:12, rest:120}, {ex:'db_shoulder_press', sets:3, lo:10, hi:12, rest:120}, {ex:'pushup', sets:2, lo:6, hi:15, rest:90},
    {ex:'db_lateral_raise', sets:3, lo:12, hi:15, rest:60}, {ex:'overhead_cable_ext', sets:3, lo:10, hi:12, rest:60}, {ex:'cable_pushdown', sets:2, lo:12, hi:15, rest:60}]}
};
const DEFAULT_WEEK = {0:null, 1:'GA', 2:'LA', 3:'PA', 4:'GB', 5:'LB', 6:'PB'};
const GYM_IDS = ['GA', 'LA', 'PA', 'GB', 'LB', 'PB'];
