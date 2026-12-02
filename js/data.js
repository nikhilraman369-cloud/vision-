/* ============================================================
   FORGE — training + nutrition data
   Phases: f = Foundation (learn form), b = Build (grow), p = Peak (strength)
   sets: { phase: [numberOfSets, "reps"] }   secs: hold time for timed moves
   ============================================================ */

const YT = (q) => 'https://www.youtube.com/results?search_query=' + encodeURIComponent(q);

const PHASES = {
  f: { name: 'Foundation', tag: 'Learn the moves', color: '#38e1ff',
       about: 'Light weights, perfect form, slow 3-second lowering on every rep. Your tendons and nervous system are learning. Stop every set with 3 reps still "in the tank". Ego = zero.' },
  b: { name: 'Build', tag: 'Grow muscle', color: '#c6ff3d',
       about: 'More sets, steady weight increases. Use double progression: when you hit the top of the rep range on ALL sets, add the smallest weight jump next time. Stop sets with 1–2 reps in the tank.' },
  p: { name: 'Peak', tag: 'Get strong', color: '#ff6b2c',
       about: 'Heavier main lifts in lower rep ranges for strength, plus pump work for size. Form still comes first — if form breaks, the set is over.' }
};

const EX = {
  /* ---------------- UPPER ---------------- */
  db_bench: {
    name: 'Dumbbell Bench Press', icon: '🏋️', muscles: 'Chest · front shoulders · triceps',
    equip: 'A pair of dumbbells + a FLAT bench (the plain padded bench, usually right next to the dumbbell rack).',
    setup: [
      'Pick up the dumbbells and sit on the END of the bench with the dumbbells standing on your thighs.',
      'Lie back slowly and, in one motion, use your knees to "kick" the dumbbells up to your chest.',
      'Feet flat on the floor, slightly wider than hips. Squeeze shoulder blades together and down (like putting them in your back pockets).'
    ],
    steps: [
      'Press the dumbbells straight up until arms are almost straight (don\'t clank them together).',
      'Lower SLOWLY (3 seconds) until the dumbbells are beside your chest, elbows at about 45° from your body — not flared out like a T.',
      'Pause 1 second at the bottom, then push up and breathe out.'
    ],
    cues: ['Elbows 45°, not 90°', 'Shoulder blades pinched the whole time', 'Wrists straight, knuckles to the ceiling'],
    mistakes: ['Flaring elbows out wide (hurts shoulders)', 'Bouncing the weight at the bottom', 'Lifting your butt off the bench'],
    start: 'Start with 7.5 kg in each hand. If 12 reps feel easy with perfect form, go up next set.',
    alt: 'Machine Chest Press — sit, grab handles at chest height, push forward. Easiest way to learn pressing.',
    yt: 'dumbbell bench press proper form for beginners', rest: 90, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '8-12'], p: [4, '6-10'] }, tempo: '3s down · 1s pause · push'
  },
  lat_pulldown: {
    name: 'Lat Pulldown', icon: '⬇️', muscles: 'Lats (back width) · biceps',
    equip: 'Lat pulldown machine — a seat with knee pads and a long bar hanging from a cable above you.',
    setup: [
      'Adjust the knee pad so your thighs are locked under it snugly.',
      'Stand up, grab the long bar a little wider than shoulder width, palms facing away.',
      'Sit down with the bar — arms straight up, chest up, lean back just slightly (10–15°).'
    ],
    steps: [
      'First pull your shoulders DOWN (away from your ears), then pull the bar to your upper chest.',
      'Think "elbows down into my back pockets", not "pull with my hands".',
      'Control the bar back up over 3 seconds until arms are straight and you feel a stretch in your lats.'
    ],
    cues: ['Chest proud, meet the bar', 'Elbows drive down', 'Full stretch at the top'],
    mistakes: ['Pulling the bar behind your neck', 'Leaning way back and swinging', 'Letting the weight yank your arms up fast'],
    start: 'Start around 20–25 kg on the stack.',
    alt: 'Single-arm cable pulldown, or band-assisted pull-ups.',
    yt: 'lat pulldown proper form beginners', rest: 90, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '8-12'], p: [4, '8-10'] }, tempo: '1s pull · 1s squeeze · 3s up'
  },
  db_shoulder_press: {
    name: 'Seated Dumbbell Shoulder Press', icon: '🙌', muscles: 'Shoulders · triceps',
    equip: 'Pair of dumbbells + adjustable bench set fully upright (90°).',
    setup: [
      'Set the bench back straight up. Sit with your back fully against the pad, feet flat.',
      'Kick the dumbbells up to shoulder height, palms facing forward, elbows slightly in front of your body.'
    ],
    steps: [
      'Press the dumbbells up and slightly together until arms are nearly straight overhead.',
      'Lower slowly (3s) back to ear/shoulder height.',
      'Keep your lower back on the pad — don\'t arch.'
    ],
    cues: ['Ribs down, back on pad', 'Forearms vertical', 'Smooth up, slow down'],
    mistakes: ['Big arch in the lower back', 'Dropping the weights too low and fast', 'Shrugging shoulders up to ears'],
    start: 'Start with 5–7.5 kg each hand.',
    alt: 'Machine Shoulder Press.',
    yt: 'seated dumbbell shoulder press form beginners', rest: 90, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '8-12'], p: [3, '6-10'] }, tempo: '3s down · push'
  },
  cable_row: {
    name: 'Seated Cable Row', icon: '🚣', muscles: 'Mid back · lats · biceps',
    equip: 'Low cable row station — a seat or bench with foot plates and a cable at floor level. Use the V-shaped (close-grip) handle.',
    setup: [
      'Clip the V-handle on. Sit, feet on the plates, knees slightly bent.',
      'Grab the handle and sit tall — chest up, back straight (not rounded).'
    ],
    steps: [
      'Pull the handle to your belly button, driving elbows back and squeezing shoulder blades together.',
      'Hold the squeeze 1 second.',
      'Let your arms go forward slowly (3s) and let your shoulder blades stretch forward — but keep your back straight.'
    ],
    cues: ['Sit tall like a king', 'Squeeze a pencil between shoulder blades', 'Torso stays still'],
    mistakes: ['Rocking your whole body back and forth', 'Rounding your lower back', 'Shrugging'],
    start: 'Start around 25–30 kg.',
    alt: 'Machine row, or chest-supported dumbbell row.',
    yt: 'seated cable row proper form beginners', rest: 90, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '10-12'], p: [3, '8-10'] }, tempo: '1s pull · 1s squeeze · 3s release'
  },
  lateral_raise: {
    name: 'Dumbbell Lateral Raise', icon: '🦅', muscles: 'Side shoulders (makes you look WIDER)',
    equip: 'A pair of LIGHT dumbbells. Seriously light.',
    setup: ['Stand tall, dumbbells at your sides, slight bend in the elbows, lean forward a tiny bit.'],
    steps: [
      'Raise the dumbbells out to the sides until your arms are parallel to the floor (shoulder height, not higher).',
      'Lead with your elbows, imagine pushing the dumbbells away to the walls.',
      'Lower slowly over 3 seconds.'
    ],
    cues: ['Push out to the walls, not up', 'Pinkies slightly up', 'No swinging'],
    mistakes: ['Using heavy weights and swinging', 'Shrugging (traps take over)', 'Going above shoulder height'],
    start: 'Start with 2.5–4 kg. Everyone uses light weights here — that\'s normal.',
    alt: 'Cable lateral raise or lateral raise machine.',
    yt: 'dumbbell lateral raise proper form', rest: 60, kind: 'reps',
    sets: { f: [3, '12-15'], b: [4, '12-15'], p: [4, '12-20'] }, tempo: '1s up · 3s down'
  },
  tricep_pushdown: {
    name: 'Cable Triceps Pushdown (Rope)', icon: '🔽', muscles: 'Triceps (2/3 of your arm size!)',
    equip: 'Cable machine with the pulley set at the TOP, rope attachment clipped on.',
    setup: ['Stand facing the machine, grab the rope ends, elbows pinned to your sides, lean forward slightly.'],
    steps: [
      'Push the rope down until arms are straight, spreading the rope ends apart at the bottom.',
      'Squeeze your triceps 1 second.',
      'Let the rope come up slowly until forearms are just past parallel — elbows NEVER move.'
    ],
    cues: ['Elbows glued to ribs', 'Only forearms move', 'Spread the rope at the bottom'],
    mistakes: ['Elbows flaring and moving forward', 'Leaning your bodyweight onto it', 'Going too heavy'],
    start: 'Start around 10–15 kg.',
    alt: 'Straight-bar pushdown, or bench dips (feet on floor).',
    yt: 'tricep rope pushdown proper form', rest: 60, kind: 'reps',
    sets: { f: [2, '12-15'], b: [3, '10-15'], p: [3, '10-12'] }, tempo: '1s down · squeeze · 2s up'
  },
  db_curl: {
    name: 'Dumbbell Biceps Curl', icon: '💪', muscles: 'Biceps',
    equip: 'A pair of dumbbells.',
    setup: ['Stand tall, dumbbells at your sides, palms facing forward, elbows by your ribs.'],
    steps: [
      'Curl the dumbbells up toward your shoulders without moving your elbows forward.',
      'Squeeze at the top for 1 second.',
      'Lower SLOWLY (3s) all the way until arms are straight — the slow lowering builds the elbow tendons.'
    ],
    cues: ['Elbows stay still', 'No body swing', 'Full straight arm at the bottom'],
    mistakes: ['Swinging your back to lift it', 'Half reps', 'Dropping the weight down fast'],
    start: 'Start with 5–7.5 kg each hand.',
    alt: 'Cable curl or EZ-bar curl.',
    yt: 'dumbbell bicep curl proper form', rest: 60, kind: 'reps',
    sets: { f: [2, '10-12'], b: [3, '10-12'], p: [3, '8-12'] }, tempo: '1s up · squeeze · 3s down'
  },
  incline_db: {
    name: 'Incline Dumbbell Press', icon: '📐', muscles: 'Upper chest · front shoulders · triceps',
    equip: 'Adjustable bench set to the 2nd or 3rd notch (about 30°) + dumbbells.',
    setup: [
      'Set the bench back to ~30° (low incline — not steep).',
      'Sit, dumbbells on thighs, lie back and kick them up to your upper chest.',
      'Shoulder blades squeezed back and down, feet flat.'
    ],
    steps: [
      'Press up until arms are nearly straight above your upper chest.',
      'Lower slowly (3s) to the sides of your upper chest, elbows ~45°.',
      'Pause 1 second, press up.'
    ],
    cues: ['Low incline, ~30°', 'Elbows tucked 45°', 'Control the bottom'],
    mistakes: ['Bench too steep (turns into a shoulder press)', 'Bouncing', 'Flaring elbows'],
    start: 'Start with 7.5 kg each hand.',
    alt: 'Incline machine press or Smith machine incline press.',
    yt: 'incline dumbbell press proper form beginners', rest: 90, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '8-12'], p: [4, '6-10'] }, tempo: '3s down · 1s pause · push'
  },
  chest_row: {
    name: 'Chest-Supported Dumbbell Row', icon: '🛶', muscles: 'Upper/mid back · lats · rear shoulders',
    equip: 'Adjustable bench set to ~30–45° incline + dumbbells.',
    setup: [
      'Lie face-DOWN on the incline bench, chest on the pad, toes on the floor.',
      'Let the dumbbells hang straight down, palms facing each other.'
    ],
    steps: [
      'Pull the dumbbells up by driving your elbows back toward your hips.',
      'Squeeze your shoulder blades together at the top for 1 second.',
      'Lower slowly (3s) to a full stretch.'
    ],
    cues: ['Chest glued to the pad', 'Elbows to hips', 'Squeeze, then stretch'],
    mistakes: ['Lifting your chest off the pad to cheat', 'Short, jerky reps'],
    start: 'Start with 7.5–10 kg each hand.',
    alt: 'Machine row (chest pad).',
    yt: 'chest supported dumbbell row form', rest: 90, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '10-12'], p: [3, '8-10'] }, tempo: '1s pull · 1s squeeze · 3s down'
  },
  assisted_pullup: {
    name: 'Assisted Pull-up (Machine)', icon: '🧗', muscles: 'Lats · biceps · grip · elbow tendons',
    equip: 'Assisted pull-up/dip machine — you kneel or stand on a padded platform that pushes you UP. MORE weight on the stack = MORE help (easier).',
    setup: [
      'Set the stack to roughly 60–70% of your bodyweight (35–40 kg) to start.',
      'Step up, grab the handles a little wider than shoulders, then kneel on the pad.'
    ],
    steps: [
      'Start hanging with arms straight. Pull shoulders down first.',
      'Pull until your chin passes the bar/handles.',
      'Lower slowly (3s) to straight arms. That slow lowering is your tendon builder.'
    ],
    cues: ['Shoulders down first', 'Chest to the bar', 'Slow on the way down'],
    mistakes: ['Kicking legs', 'Half reps', 'Dropping fast'],
    start: 'Every 1–2 weeks, REMOVE 5 kg of assistance when you can do all reps cleanly.',
    alt: 'Band-assisted pull-ups, or more lat pulldowns.',
    yt: 'assisted pull up machine how to use', rest: 90, kind: 'reps',
    sets: { f: [3, '6-8'], b: [3, '6-10'], p: [4, '5-8'] }, tempo: '1s up · 3s down'
  },
  machine_fly: {
    name: 'Pec Deck (Machine Fly)', icon: '🦋', muscles: 'Chest',
    equip: 'Pec deck / fly machine — a seat with two big swinging arms with handles.',
    setup: ['Set the seat so the handles are at chest height. Sit with your back flat on the pad. Slight bend in elbows.'],
    steps: [
      'Bring the handles together in front of your chest like hugging a big tree.',
      'Squeeze your chest hard for 1 second.',
      'Open back slowly (3s) until you feel a stretch across your chest.'
    ],
    cues: ['Hug a tree', 'Squeeze 1 sec', 'Stretch, don\'t strain'],
    mistakes: ['Going so far back your shoulders hurt', 'Bending the elbows too much (turns into a press)'],
    start: 'Start around 20–30 kg.',
    alt: 'Cable crossover fly or dumbbell fly.',
    yt: 'pec deck machine fly proper form', rest: 60, kind: 'reps',
    sets: { f: [2, '12-15'], b: [3, '12-15'], p: [3, '10-15'] }, tempo: '1s in · squeeze · 3s out'
  },
  face_pull: {
    name: 'Cable Face Pull', icon: '🎯', muscles: 'Rear shoulders · upper back · shoulder health',
    equip: 'Cable machine with pulley at FACE height or higher, rope attachment.',
    setup: ['Grab the rope with palms facing down/in, step back until arms are straight, stand tall.'],
    steps: [
      'Pull the rope toward your FOREHEAD, splitting the rope apart.',
      'At the end, rotate so your hands end up beside your ears (like a double-biceps pose).',
      'Return slowly.'
    ],
    cues: ['Pull to forehead, not chest', 'Hands finish by ears', 'Light and controlled'],
    mistakes: ['Going too heavy and leaning back', 'Pulling to the neck'],
    start: 'Start light, 10–15 kg. This is a health move — keeps shoulders safe while you bench.',
    alt: 'Band pull-aparts, or reverse pec deck.',
    yt: 'cable face pull proper form', rest: 60, kind: 'reps',
    sets: { f: [2, '15'], b: [3, '12-15'], p: [3, '12-15'] }, tempo: '1s pull · 1s hold · 2s return'
  },
  hammer_curl: {
    name: 'Hammer Curl', icon: '🔨', muscles: 'Biceps · forearms (arm thickness)',
    equip: 'A pair of dumbbells.',
    setup: ['Stand tall, dumbbells at sides, palms facing your body (like holding hammers).'],
    steps: [
      'Curl up keeping palms facing each other the entire time.',
      'Squeeze at the top.',
      'Lower slowly (3s).'
    ],
    cues: ['Thumbs up the whole time', 'Elbows still', 'Slow down'],
    mistakes: ['Swinging', 'Elbows drifting forward'],
    start: 'Start with 6–8 kg each hand.',
    alt: 'Rope cable hammer curl.',
    yt: 'hammer curl proper form', rest: 60, kind: 'reps',
    sets: { f: [2, '10-12'], b: [3, '10-12'], p: [3, '8-12'] }, tempo: '1s up · 3s down'
  },
  oh_tricep: {
    name: 'Overhead Cable Triceps Extension', icon: '🙆', muscles: 'Triceps (long head — biggest part)',
    equip: 'Cable machine, rope attached, pulley set LOW.',
    setup: [
      'Grab the rope, turn your back to the machine and bring the rope behind your head.',
      'Step forward into a split stance, lean forward slightly, elbows pointing forward/up.'
    ],
    steps: [
      'Straighten your arms forward/up over your head.',
      'Slowly bend elbows to let the rope go back behind your head (3s) — feel the stretch.',
      'Elbows stay in place; only forearms move.'
    ],
    cues: ['Elbows point forward', 'Big stretch', 'Only forearms move'],
    mistakes: ['Elbows flaring out wide', 'Arching your lower back'],
    start: 'Start around 10 kg.',
    alt: 'Overhead dumbbell extension (one dumbbell, both hands).',
    yt: 'overhead cable tricep extension form', rest: 60, kind: 'reps',
    sets: { f: [2, '12-15'], b: [3, '10-15'], p: [3, '10-12'] }, tempo: '1s up · 3s down'
  },

  /* ---------------- LOWER ---------------- */
  goblet_squat: {
    name: 'Goblet Squat', icon: '🏆', muscles: 'Quads · glutes · core · knee tendons',
    equip: 'One dumbbell (or kettlebell). Optional: a small plate under your heels if your ankles are stiff.',
    setup: [
      'Hold ONE dumbbell vertically against your chest with both hands (like holding a goblet).',
      'Feet shoulder-width, toes turned out a little (~15°).'
    ],
    steps: [
      'Breathe in, brace your belly like someone will poke it.',
      'Sit DOWN between your heels over 3 seconds, chest up, knees going out over your toes.',
      'Go as low as you can while keeping your back straight (thighs at least parallel). Pause 1s.',
      'Drive through your whole foot to stand up.'
    ],
    cues: ['Sit between your heels', 'Knees out over toes', 'Chest proud, elbows inside knees'],
    mistakes: ['Knees caving inward', 'Heels lifting off the floor', 'Rounding your back at the bottom'],
    start: 'Start with 8–12 kg.',
    alt: 'Bodyweight box squat to a bench.',
    yt: 'goblet squat proper form beginners', rest: 90, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '8-12'], p: [4, '6-10'] }, tempo: '3s down · 1s pause · stand'
  },
  leg_press: {
    name: 'Leg Press', icon: '🦵', muscles: 'Quads · glutes',
    equip: 'Leg press machine — you sit reclined and push a big platform away with your feet. Look for the safety handles at your sides.',
    setup: [
      'Sit back with your back and butt FLAT on the pad.',
      'Feet shoulder-width in the middle of the platform.',
      'Push the platform up a bit, then turn the safety handles to release it.'
    ],
    steps: [
      'Lower the platform slowly (3s) until your knees are at about 90° — stop BEFORE your lower back peels off the seat.',
      'Push through your whole foot back up.',
      'Stop just short of locking your knees straight.'
    ],
    cues: ['Lower back stays glued', 'Knees track over toes', 'Never lock knees'],
    mistakes: ['Going so deep your butt lifts (back injury risk)', 'Locking out knees hard', 'Bouncing at the bottom'],
    start: 'Start with the empty sled or +20 kg. Add 10 kg when all sets reach the top of the range.',
    alt: 'Hack squat machine.',
    yt: 'leg press proper form beginners', rest: 120, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '10-12'], p: [3, '8-10'] }, tempo: '3s down · push'
  },
  leg_curl: {
    name: 'Leg Curl (Machine)', icon: '🦿', muscles: 'Hamstrings · knee health',
    equip: 'Seated or lying leg curl machine — a pad goes on the back of your lower legs, just above the heels.',
    setup: [
      'Adjust so your knees line up with the machine\'s pivot point (the round joint).',
      'Ankle pad sits just above your heels.'
    ],
    steps: [
      'Curl your heels toward your butt.',
      'Squeeze 1 second.',
      'Return slowly over 3 seconds.'
    ],
    cues: ['Knees on the pivot', 'Hips stay down', 'Slow return'],
    mistakes: ['Hips lifting up', 'Jerking the weight'],
    start: 'Start around 15–25 kg.',
    alt: 'Swiss ball hamstring curl.',
    yt: 'leg curl machine proper form', rest: 60, kind: 'reps',
    sets: { f: [2, '12-15'], b: [3, '10-12'], p: [3, '10-12'] }, tempo: '1s curl · squeeze · 3s back'
  },
  leg_ext: {
    name: 'Slow Leg Extension (Tendon Tempo)', icon: '🦾', muscles: 'Quads · patellar (knee) tendon',
    equip: 'Leg extension machine — seat with a pad in front of your lower shins.',
    setup: ['Back against the pad, knee joint lined up with the machine pivot, shin pad just above your ankles.'],
    steps: [
      'Straighten your legs over 3 seconds.',
      'HOLD at the top for 2 seconds, squeezing your quads.',
      'Lower over 3 seconds. Slow and heavy-ish = stronger knee tendons.'
    ],
    cues: ['3 up · 2 hold · 3 down', 'Hold the handles', 'No kicking'],
    mistakes: ['Kicking the weight up fast', 'Butt lifting off the seat'],
    start: 'Start around 15–20 kg. If your knee feels "pinchy", reduce the range.',
    alt: 'Spanish squat or wall sit.',
    yt: 'leg extension machine proper form', rest: 60, kind: 'reps',
    sets: { f: [3, '10'], b: [3, '10-12'], p: [3, '8-10'] }, tempo: '3s up · 2s hold · 3s down'
  },
  calf_raise: {
    name: 'Standing Calf Raise', icon: '🦶', muscles: 'Calves · Achilles tendon',
    equip: 'Standing calf raise machine, Smith machine, or just a step while holding a dumbbell.',
    setup: ['Balls of your feet on the edge of the platform, heels hanging off, legs straight.'],
    steps: [
      'Lower your heels down as far as possible — PAUSE 2 seconds in the stretch.',
      'Rise up onto your toes as high as you can, squeeze 1 second.',
      'Lower slowly.'
    ],
    cues: ['2s pause at the bottom', 'Full range', 'No bouncing'],
    mistakes: ['Tiny bouncy reps', 'Bending knees to cheat'],
    start: 'Start light; range of motion matters more than weight.',
    alt: 'Single-leg calf raise on a stair.',
    yt: 'standing calf raise proper form', rest: 60, kind: 'reps',
    sets: { f: [3, '12-15'], b: [3, '12-15'], p: [4, '10-15'] }, tempo: '2s pause bottom · 1s squeeze top'
  },
  plank: {
    name: 'Plank', icon: '🧱', muscles: 'Core · abs',
    equip: 'Floor / mat.',
    setup: ['Forearms on the floor, elbows under shoulders, legs straight back, on your toes.'],
    steps: ['Squeeze glutes and tense your abs like bracing for a punch.', 'Body in one straight line from head to heels.', 'Breathe slowly. Hold.'],
    cues: ['Squeeze butt', 'Tuck ribs down', 'Straight line'],
    mistakes: ['Hips sagging', 'Butt in the air', 'Holding your breath'],
    start: 'If you shake and lose form, stop — quality over time.',
    alt: 'Knee plank.',
    yt: 'how to plank properly', rest: 45, kind: 'time',
    sets: { f: [3, '30s'], b: [3, '40s'], p: [3, '50s'] }, secs: { f: 30, b: 40, p: 50 }, tempo: 'Hold'
  },
  db_rdl: {
    name: 'Dumbbell Romanian Deadlift', icon: '🔱', muscles: 'Hamstrings · glutes · lower back',
    equip: 'A pair of dumbbells.',
    setup: ['Stand tall, feet hip-width, dumbbells in front of your thighs, knees slightly bent (soft knees — and they STAY that way).'],
    steps: [
      'Push your hips BACK like closing a car door with your butt. Dumbbells slide down along your thighs.',
      'Keep your back flat and go down until you feel a big stretch in your hamstrings (usually just below the knees).',
      'Squeeze your glutes and drive hips forward to stand up.'
    ],
    cues: ['Hips back, not down', 'Weights stay close to legs', 'Flat back, proud chest'],
    mistakes: ['Rounding your back', 'Squatting instead of hinging', 'Letting weights drift away from body'],
    start: 'Start with 10 kg each hand. This is a STRETCH move — feel the hamstrings.',
    alt: 'Cable pull-through.',
    yt: 'dumbbell romanian deadlift proper form beginners', rest: 120, kind: 'reps',
    sets: { f: [3, '10-12'], b: [3, '8-12'], p: [4, '6-10'] }, tempo: '3s down · 1s stretch · up'
  },
  split_squat: {
    name: 'Dumbbell Split Squat', icon: '🦩', muscles: 'Quads · glutes · balance',
    equip: 'Pair of dumbbells (start without them).',
    setup: ['Take a long step: one foot forward, one back, both feet pointing forward, back heel up. Hold onto something for balance if needed.'],
    steps: [
      'Drop your BACK knee straight down toward the floor (3s) — like an elevator, not forward.',
      'Stop just before the knee touches.',
      'Push through the front foot to come up. Do all reps on one side, then switch.'
    ],
    cues: ['Elevator down', 'Front knee over toes', 'Torso tall'],
    mistakes: ['Feet on a "tightrope" (too narrow)', 'Bouncing off the back knee'],
    start: 'Week 1: bodyweight. Then 5 kg each hand and build up.',
    alt: 'Leg press single-leg, or reverse lunge.',
    yt: 'dumbbell split squat proper form', rest: 90, kind: 'reps',
    sets: { f: [2, '8-10 / leg'], b: [3, '8-12 / leg'], p: [3, '8-10 / leg'] }, tempo: '3s down · push'
  },
  farmer_carry: {
    name: "Farmer's Carry", icon: '🧳', muscles: 'Grip · forearm tendons · traps · core',
    equip: 'Two HEAVY dumbbells and ~20 m of free space.',
    setup: ['Deadlift the dumbbells up with a flat back, stand tall, shoulders back and down.'],
    steps: ['Walk with short, controlled steps for the time target.', 'Don\'t let the dumbbells bang your legs.', 'Set them down with a flat back.'],
    cues: ['Crush the handles', 'Tall posture', 'Short steps'],
    mistakes: ['Leaning to one side', 'Shoulders rolling forward'],
    start: 'Start with 15–17.5 kg each hand. Builds the tendons in your hands, wrists and forearms like crazy.',
    alt: 'Dead hang on a bar.',
    yt: 'farmers carry proper form', rest: 90, kind: 'time',
    sets: { f: [3, '30s'], b: [3, '40s'], p: [3, '45s'] }, secs: { f: 30, b: 40, p: 45 }, tempo: 'Walk'
  },
  wrist_curl: {
    name: 'Wrist Curl + Reverse Wrist Curl', icon: '🤚', muscles: 'Forearms · wrist & elbow tendons',
    equip: 'Light dumbbells + a bench to rest your forearms on.',
    setup: ['Kneel next to a bench, forearms flat on it, wrists hanging off the edge.'],
    steps: [
      'Palms UP: curl the dumbbell up with your wrist only, lower slowly (3s). That\'s one set.',
      'Then palms DOWN (reverse) with a lighter weight — same slow tempo.',
      'Alternate palms-up and palms-down sets.'
    ],
    cues: ['Only wrists move', 'Slow 3s lowering', 'Light weight, full range'],
    mistakes: ['Going heavy and jerky', 'Lifting the forearms off the bench'],
    start: 'Palms-up 5–7.5 kg, palms-down 2.5–4 kg.',
    alt: 'Towel wringing, or rice-bucket hand work.',
    yt: 'wrist curl and reverse wrist curl form', rest: 45, kind: 'reps',
    sets: { f: [2, '15'], b: [3, '15'], p: [3, '12-15'] }, tempo: '1s up · 3s down'
  },
  hanging_knee_raise: {
    name: 'Hanging Knee Raise', icon: '🎋', muscles: 'Abs · hip flexors · grip',
    equip: 'Pull-up bar (home) or captain\'s chair in the gym (arm pads + back pad).',
    setup: ['Hang from the bar with straight arms, shoulders pulled slightly down (not fully relaxed).'],
    steps: [
      'Bring your knees up toward your chest by curling your pelvis up — don\'t just lift the legs.',
      'Pause 1 second.',
      'Lower slowly. No swinging.'
    ],
    cues: ['Curl the pelvis', 'No swinging', 'Slow down'],
    mistakes: ['Swinging like a pendulum', 'Only going to 90° with no curl'],
    start: 'If grip fails first, use the captain\'s chair or lie on the floor (lying leg raise).',
    alt: 'Lying leg raise on the floor.',
    yt: 'hanging knee raise proper form', rest: 60, kind: 'reps',
    sets: { f: [3, '8-10'], b: [3, '10-12'], p: [3, '12-15'] }, tempo: '1s up · pause · 2s down'
  },

  /* ---------------- HOME / PULL-UP BAR / TENDON ---------------- */
  dead_hang: {
    name: 'Dead Hang', icon: '🐒', muscles: 'Grip · shoulder & finger tendons · spine decompression',
    equip: 'Your pull-up bar at home.',
    setup: ['Grab the bar shoulder-width, palms facing away. Step off so you hang with straight arms.'],
    steps: ['Relax your body and just hang. Breathe.', 'Keep a tiny bit of tension in shoulders (don\'t fully collapse if it hurts).', 'Step down when the timer ends or grip gives.'],
    cues: ['Breathe slow', 'Full grip, thumbs around', 'Relax legs'],
    mistakes: ['Jumping down and landing hard', 'Bending arms'],
    start: 'Can\'t hang the full time? Do it in pieces — total time counts.',
    alt: 'Feet-assisted hang (toes touching a chair).',
    yt: 'dead hang benefits how to do properly', rest: 60, kind: 'time',
    sets: { f: [3, '20s'], b: [3, '30s'], p: [3, '45s'] }, secs: { f: 20, b: 30, p: 45 }, tempo: 'Hold'
  },
  scap_pull: {
    name: 'Scapular Pull-ups', icon: '🪽', muscles: 'Lower traps · shoulder stability (pull-up foundation)',
    equip: 'Pull-up bar.',
    setup: ['Hang from the bar with straight arms.'],
    steps: [
      'WITHOUT bending your arms, pull your shoulder blades down and back — your body rises a few centimetres.',
      'Hold 2 seconds.',
      'Slowly let them back up to a full hang.'
    ],
    cues: ['Arms stay straight', 'Shoulders away from ears', 'Hold 2s'],
    mistakes: ['Bending the elbows', 'Rushing'],
    start: 'This teaches the first part of every pull-up.',
    alt: 'Scap pulls on the lat pulldown.',
    yt: 'scapular pull ups how to', rest: 60, kind: 'reps',
    sets: { f: [3, '8'], b: [3, '10'], p: [2, '10'] }, tempo: '1s down · 2s hold · 2s up'
  },
  negative_pullup: {
    name: 'Negative Pull-ups (5s lowering)', icon: '🪂', muscles: 'Lats · biceps · elbow & shoulder tendons',
    equip: 'Pull-up bar + a chair/stool to step on.',
    setup: ['Stand on the chair so your chin is already ABOVE the bar. Grab the bar, palms away, shoulder-width.'],
    steps: [
      'Step off the chair and hold yourself at the top (chin over bar).',
      'Lower yourself as SLOWLY as you can — aim for 5 seconds — to straight arms.',
      'Step back on the chair and repeat. This is how you earn your first pull-up.'
    ],
    cues: ['5 seconds down', 'Shoulders down', 'Full straight arm at the bottom'],
    mistakes: ['Dropping fast', 'Jumping to the top (use the chair)'],
    start: 'Can\'t control 5 seconds yet? Do your best — 3s is fine in week 1.',
    alt: 'Assisted negative with a band.',
    yt: 'negative pull ups for beginners how to', rest: 90, kind: 'reps',
    sets: { f: [3, '3-4'], b: [4, '4-5'], p: [4, '5-6'] }, tempo: '5s down'
  },
  pushup: {
    name: 'Push-ups', icon: '⬆️', muscles: 'Chest · shoulders · triceps · core',
    equip: 'Floor. Easier version: hands on a bed, table or wall.',
    setup: ['Hands slightly wider than shoulders, body straight from head to heels, squeeze glutes.'],
    steps: [
      'Lower your chest to the floor over 2–3 seconds, elbows at 45° (like an arrow, not a T).',
      'Chest touches (or nearly touches) the floor.',
      'Push the floor away to come up.'
    ],
    cues: ['Arrow, not a T', 'Body like a plank', 'Chest leads, not chin'],
    mistakes: ['Hips sagging', 'Half reps', 'Flaring elbows'],
    start: 'Can\'t do 8 clean? Hands on a bed/table (incline push-up). Stop each set 1–2 reps before failure.',
    alt: 'Incline push-up (hands on bed/table).',
    yt: 'how to do a proper push up beginners', rest: 60, kind: 'reps',
    sets: { f: [3, '6-10'], b: [3, '10-15'], p: [4, 'max (stop 1 before failure)'] }, tempo: '2s down · push'
  },
  wall_sit: {
    name: 'Wall Sit (Isometric)', icon: '🪑', muscles: 'Quads · patellar (knee) tendon',
    equip: 'A wall.',
    setup: ['Back flat against the wall, slide down until thighs are about parallel to the floor, knees over ankles.'],
    steps: ['Hold. Push your back into the wall.', 'Breathe steadily.', 'Isometric holds are one of the best things for tendon strength and knee pain.'],
    cues: ['Back flat', 'Knees over ankles', 'Breathe'],
    mistakes: ['Hands pushing on thighs', 'Knees going past toes'],
    start: 'Too hard? Slide up a little higher.',
    alt: 'Spanish squat with a band.',
    yt: 'wall sit proper form', rest: 60, kind: 'time',
    sets: { f: [3, '30s'], b: [3, '45s'], p: [3, '60s'] }, secs: { f: 30, b: 45, p: 60 }, tempo: 'Hold'
  },
  slow_calf: {
    name: 'Single-leg Slow Calf Raise (stair)', icon: '🪜', muscles: 'Calves · Achilles tendon',
    equip: 'A stair or step + wall/railing for balance.',
    setup: ['Ball of ONE foot on the stair edge, heel hanging off, other foot lifted. Hand on the wall for balance.'],
    steps: ['Rise up high (1s), hold 1s.', 'Lower over 3 seconds into a deep stretch.', 'Do all reps, then switch legs.'],
    cues: ['3s down', 'Full stretch', 'Use the wall for balance, not for lifting'],
    mistakes: ['Bouncing', 'Short range'],
    start: 'Too hard? Use both feet.',
    alt: 'Two-leg calf raise.',
    yt: 'single leg calf raise on step form', rest: 45, kind: 'reps',
    sets: { f: [2, '10 / leg'], b: [3, '12 / leg'], p: [3, '15 / leg'] }, tempo: '1s up · 1s hold · 3s down'
  },
  tib_raise: {
    name: 'Tibialis Wall Raise', icon: '🦶', muscles: 'Shins · knee & ankle resilience',
    equip: 'A wall.',
    setup: ['Lean your back on a wall, feet ~30–50 cm in front of you, legs straight.'],
    steps: ['Lift your toes up toward your shins as high as possible.', 'Lower slowly.', 'Feel the burn in the front of your shins.'],
    cues: ['Toes to the sky', 'Slow down', 'Further feet = harder'],
    mistakes: ['Tiny range', 'Rushing'],
    start: 'Go until you feel a burn, ~15–25 reps.',
    alt: 'Seated toe raises.',
    yt: 'tibialis raise against wall how to', rest: 45, kind: 'reps',
    sets: { f: [2, '15'], b: [2, '20'], p: [3, '20-25'] }, tempo: '1s up · 2s down'
  },
  pullup_attempt: {
    name: 'Pull-up / Chin-up Practice', icon: '🔝', muscles: 'Lats · biceps · grip · tendons',
    equip: 'Pull-up bar. Chin-up = palms facing you (easier). Pull-up = palms away.',
    setup: ['Hang with straight arms. Chin-up grip if you can\'t do a pull-up yet.'],
    steps: [
      'Pull shoulders down, then pull your chest toward the bar until chin clears it.',
      'Lower slowly (3s) to straight arms.',
      'Can\'t do one yet? Do negatives (step on a chair, lower slowly) — they count!'
    ],
    cues: ['Shoulders down first', 'Chest to bar', '3s down'],
    mistakes: ['Kipping/swinging', 'Half reps', 'Going to complete failure every set'],
    start: 'Goal: your first clean rep by mid-January, 5+ reps by the end of February.',
    alt: 'Negative pull-ups.',
    yt: 'how to do your first pull up beginners', rest: 120, kind: 'reps',
    sets: { f: [4, 'max or 3 negatives'], b: [4, 'max or 5 negatives'], p: [5, 'max (leave 1 in tank)'] }, tempo: '1s up · 3s down'
  },
  chin_hold: {
    name: 'Chin-up Top Hold (Isometric)', icon: '⏸️', muscles: 'Biceps · lats · elbow tendons',
    equip: 'Pull-up bar + chair.',
    setup: ['Stand on a chair, grab the bar palms facing you, chin over the bar.'],
    steps: ['Step off the chair and HOLD the top position — chin above the bar.', 'Squeeze everything.', 'When you start sinking, lower slowly.'],
    cues: ['Chin over bar', 'Elbows tight to body', 'Slow exit'],
    mistakes: ['Dropping suddenly at the end'],
    start: 'Even 5 seconds is a win in week 1.',
    alt: 'Hold at the halfway point (arms at 90°).',
    yt: 'flexed arm hang how to', rest: 90, kind: 'time',
    sets: { f: [3, '10s'], b: [3, '15s'], p: [3, '20s'] }, secs: { f: 10, b: 15, p: 20 }, tempo: 'Hold'
  },
  pike_pushup: {
    name: 'Pike Push-up', icon: '🔺', muscles: 'Shoulders · triceps',
    equip: 'Floor.',
    setup: ['Start in a push-up, then walk your feet in so your hips go up high — your body makes an upside-down V.'],
    steps: ['Bend elbows and lower the top of your head toward the floor between your hands (3s).', 'Push back up.', 'Elbows slightly in, not flared.'],
    cues: ['Hips high', 'Head goes forward of hands (triangle)', 'Slow down'],
    mistakes: ['Hips dropping (turns into a push-up)', 'Flaring elbows'],
    start: 'Hard? Use a smaller range or put hands on a step.',
    alt: 'Elevated hands pike push-up.',
    yt: 'pike push up proper form beginners', rest: 60, kind: 'reps',
    sets: { f: [3, '5-8'], b: [3, '6-10'], p: [3, '8-12'] }, tempo: '3s down · push'
  },
  machine_chest_press: {
    name: 'Machine Chest Press', icon: '🛡️', muscles: 'Chest · front shoulders · triceps',
    equip: 'Chest press machine — a seat with a back pad and two handles at chest height that you push forward.',
    setup: ['Adjust the seat so the handles line up with the MIDDLE of your chest.', 'Back flat on the pad, feet flat, shoulder blades squeezed back.'],
    steps: ['Push the handles forward until arms are nearly straight (don\'t lock).', 'Return slowly (3s) until you feel a stretch in your chest.', 'Keep elbows ~45° from your body.'],
    cues: ['Handles at mid-chest', 'Shoulders stay back', 'Slow return'],
    mistakes: ['Seat too high or low', 'Shoulders rolling forward at the end', 'Slamming the stack'],
    start: 'Start around 20–25 kg.',
    alt: 'Dumbbell bench press or push-ups.',
    yt: 'machine chest press proper form beginners', rest: 90, kind: 'reps',
    sets: { f: [2, '10-12'], b: [3, '10-12'], p: [3, '8-12'] }, tempo: '1s push · 3s back'
  },
  assisted_dip: {
    name: 'Assisted Dip (Machine)', icon: '🔻', muscles: 'Chest · triceps · front shoulders',
    equip: 'The same assisted pull-up/dip machine — use the lower dip handles. MORE weight = MORE help.',
    setup: ['Set the assistance to about 35–40 kg.', 'Grab the dip handles, kneel on the pad with arms straight, lean forward slightly.'],
    steps: ['Lower yourself over 3 seconds until your upper arms are about parallel to the floor.', 'Push back up to straight arms.', 'Keep shoulders DOWN, away from your ears.'],
    cues: ['Lean slightly forward', 'Stop at parallel', 'Shoulders down'],
    mistakes: ['Going too deep (shoulder pain)', 'Shrugging', 'Dropping fast'],
    start: 'Remove 5 kg of assistance when all reps feel clean.',
    alt: 'Bench dips with feet on the floor, or close-grip push-ups.',
    yt: 'assisted dip machine proper form', rest: 90, kind: 'reps',
    sets: { f: [2, '8-10'], b: [3, '8-12'], p: [3, '6-10'] }, tempo: '3s down · push'
  },
  machine_preacher: {
    name: 'Preacher Curl (Machine or EZ-bar)', icon: '🪨', muscles: 'Biceps (peak) · elbow tendons',
    equip: 'Preacher curl machine/bench — a slanted pad you rest the back of your arms on.',
    setup: ['Set the seat so your armpits sit snug at the top of the pad.', 'Arms flat on the pad, grab the handles/bar palms up.'],
    steps: ['Curl up, squeeze 1 second.', 'Lower SLOWLY (3s) until arms are almost straight.', 'Don\'t let the weight drop at the bottom — that\'s where elbows get hurt.'],
    cues: ['Armpits on the pad', 'Slow at the bottom', 'Squeeze at the top'],
    mistakes: ['Lifting elbows off the pad', 'Dropping into a straight arm'],
    start: 'Start light: 10–15 kg machine or empty EZ-bar.',
    alt: 'Cable curl or dumbbell curl.',
    yt: 'preacher curl machine proper form', rest: 60, kind: 'reps',
    sets: { f: [2, '10-12'], b: [3, '10-12'], p: [3, '8-12'] }, tempo: '1s up · 3s down'
  }
};

/* ---------------- HOME (daily, before gym) ---------------- */
const HOME = {
  legs: {
    name: 'Leg Tendons', icon: '🦵', dur: '~12 min', color: '#38e1ff',
    warmup: ['1 min marching / jumping jacks', '10 arm circles each way + 10 shoulder rolls', '10 slow bodyweight squats + 10 leg swings each leg'],
    ex: ['wall_sit', 'slow_calf', 'tib_raise']
  },
  bar: {
    name: 'Bar Tendons', icon: '🐒', dur: '~15 min', color: '#ffd23d',
    warmup: ['1 min jumping jacks', '10 arm circles each way + 10 shoulder rolls', '10 slow bodyweight squats'],
    ex: ['dead_hang', 'scap_pull', 'negative_pullup', 'chin_hold']
  }
};

/* ---------------- GYM SESSIONS ---------------- */
const GYM_WARM = ['5 min easy treadmill / cycle', 'First exercise: 2 light warm-up sets (~50% weight × 10, then × 5)'];
const SESSIONS = {
  upperA: { name: 'Upper Body A', short: 'Upper A', home: 'legs', dur: '~55 min', icon: '🔥', color: '#ff6b2c',
    focus: 'Chest · back · shoulders · arms', warmup: GYM_WARM,
    ex: ['db_bench', 'lat_pulldown', 'db_shoulder_press', 'cable_row', 'lateral_raise', 'tricep_pushdown', 'db_curl'] },
  lowerA: { name: 'Lower Body A', short: 'Lower A', home: 'bar', dur: '~50 min', icon: '⚡', color: '#c6ff3d',
    focus: 'Quads · glutes · knee tendons · core', warmup: ['5 min on the cycle', '10 bodyweight squats + 10 lunges each leg', 'Goblet squat: 2 light warm-up sets'],
    ex: ['goblet_squat', 'leg_press', 'leg_curl', 'leg_ext', 'calf_raise', 'plank'] },
  armsDelts: { name: 'Arms & Shoulders', short: 'Arms', home: 'legs', dur: '~45 min', icon: '💪', color: '#ff3d7f',
    focus: 'Biceps · triceps · side & rear delts (the "big arms" day)', warmup: GYM_WARM,
    ex: ['assisted_dip', 'lateral_raise', 'machine_preacher', 'tricep_pushdown', 'face_pull'] },
  upperB: { name: 'Upper Body B', short: 'Upper B', home: 'legs', dur: '~55 min', icon: '💥', color: '#ff6b2c',
    focus: 'Upper chest · back thickness · arms · shoulder health', warmup: GYM_WARM,
    ex: ['incline_db', 'chest_row', 'assisted_pullup', 'machine_fly', 'face_pull', 'hammer_curl', 'oh_tricep'] },
  lowerB: { name: 'Lower Body B + Grip', short: 'Lower B', home: 'bar', dur: '~55 min', icon: '🌪️', color: '#b18cff',
    focus: 'Hamstrings · glutes · grip & forearm tendons · abs', warmup: ['5 min on the cycle', '10 good-mornings (hands on head, hinge hips back) + 10 lunges each leg', 'RDL: 1–2 light warm-up sets'],
    ex: ['db_rdl', 'split_squat', 'leg_curl', 'calf_raise', 'farmer_carry', 'wrist_curl', 'hanging_knee_raise'] },
  chestBack: { name: 'Chest & Back Pump', short: 'Pump', home: 'bar', dur: '~45 min', icon: '🌊', color: '#38e1ff',
    focus: 'Extra chest & back volume for size · abs. Moderate weights, chase the pump.', warmup: GYM_WARM,
    ex: ['machine_chest_press', 'cable_row', 'lat_pulldown', 'hanging_knee_raise'] },
  rest: { name: 'Recovery Day', short: 'Rest', home: null, dur: '20–30 min (optional)', icon: '🌙', color: '#8a93a6',
    focus: 'Muscles GROW when you rest. Eat your targets. Sleep 8 hours.', warmup: [],
    recovery: ['20–30 min easy walk outside', '5 min stretching: hamstrings, chest (doorway stretch), hip flexors', 'Optional: 2 × 20s dead hang', 'Still hit your calories + protein — growth happens today', 'Sleep 8+ hours'],
    ex: [] }
};

/* JS getDay(): 0 = Sun ... 6 = Sat */
const WEEK = { 1: 'upperA', 2: 'lowerA', 3: 'armsDelts', 4: 'upperB', 5: 'lowerB', 6: 'chestBack', 0: 'rest' };

/* ---------------- FOOD QUICK-ADD (approx values) ---------------- */
const FOODS = [
  { n: '2 Eggs', e: '🥚', k: 140, p: 12, c: 1, f: 10 },
  { n: '100g Chicken', e: '🍗', k: 165, p: 31, c: 0, f: 4 },
  { n: 'Chicken curry bowl', e: '🍛', k: 300, p: 25, c: 8, f: 18 },
  { n: '100g Fish', e: '🐟', k: 150, p: 25, c: 0, f: 5 },
  { n: '100g Mutton', e: '🥩', k: 250, p: 25, c: 0, f: 16 },
  { n: 'Chicken biryani plate', e: '🍚', k: 550, p: 28, c: 65, f: 18 },
  { n: 'Milk 250 ml', e: '🥛', k: 150, p: 8, c: 12, f: 8 },
  { n: 'Curd 200 g', e: '🥣', k: 120, p: 7, c: 9, f: 6 },
  { n: '100g Paneer', e: '🧀', k: 265, p: 18, c: 3, f: 20 },
  { n: 'Whey scoop', e: '🥤', k: 120, p: 24, c: 3, f: 2 },
  { n: '1 Roti', e: '🫓', k: 110, p: 3, c: 18, f: 3 },
  { n: 'Rice 1 cup', e: '🍚', k: 200, p: 4, c: 44, f: 1 },
  { n: 'Dal bowl', e: '🍲', k: 180, p: 9, c: 25, f: 5 },
  { n: 'Banana', e: '🍌', k: 105, p: 1, c: 27, f: 0 },
  { n: 'Peanut butter 2 tbsp', e: '🥜', k: 190, p: 8, c: 6, f: 16 },
  { n: 'Oats 50 g', e: '🌾', k: 190, p: 7, c: 33, f: 4 },
  { n: 'Bread slice', e: '🍞', k: 75, p: 3, c: 14, f: 1 },
  { n: 'Peanuts 30 g', e: '🌰', k: 170, p: 7, c: 5, f: 14 },
  { n: 'Soya chunks 50 g', e: '🫘', k: 170, p: 26, c: 16, f: 1 },
  { n: 'Ghee 1 tbsp', e: '🧈', k: 120, p: 0, c: 0, f: 14 },
  { n: 'Poha / Upma plate', e: '🍽️', k: 250, p: 5, c: 40, f: 8 },
  { n: 'MASS SHAKE', e: '🚀', k: 700, p: 30, c: 85, f: 28, note: '400 ml milk + banana + 50 g oats + 2 tbsp PB (+ whey = +24 g protein)' }
];

const RULES = [
  { t: 'Pick the right weight', d: 'Choose a weight where the last 2–3 reps are HARD but your form stays perfect. If you could do 5+ more reps, it\'s too light. If form breaks, it\'s too heavy.' },
  { t: 'Double progression (how you grow)', d: 'Each exercise has a rep range (e.g. 8–12). Stay at the same weight until you hit 12 on ALL sets. Next session, add the smallest jump (1–2.5 kg dumbbells, 5 kg machines) and work back up from 8.' },
  { t: 'Slow down = stronger tendons', d: 'Tendons adapt to slow, heavy-ish, controlled loading — not speed. Every rep: 3 seconds lowering. Isometric holds (wall sit, dead hang, chin hold) are tendon gold. Tendons adapt slower than muscle, so never jump weights fast.' },
  { t: 'Missed a day? Don\'t double up.', d: 'Just do today\'s plan (or tap "Swap" to do the missed session). Consistency over 88 days beats any single perfect day.' },
  { t: 'Pain rule', d: 'Muscle burn and soreness = good. Sharp pain, joint pinching or pain that gets worse during a set = stop that exercise and use the easier alternative.' },
  { t: 'Sleep is a workout', d: '7.5–9 hours. Growth hormone is released in deep sleep. Skinny guys who sleep 6 hours stay skinny.' },
  { t: 'Gym confidence', d: 'Everyone in the gym was a beginner once and nobody is watching you as much as you think. Wipe the equipment, re-rack your weights, and it\'s totally fine to ask staff "how do I set up this machine?" Use the video button before you walk to the machine.' },
  { t: 'Tendon booster (optional)', d: 'Research suggests ~10–15 g collagen or gelatin + vitamin C (e.g. an orange / amla) 30–60 min before training may support tendon collagen building. Not required — food + training + sleep are the main drivers.' }
];
