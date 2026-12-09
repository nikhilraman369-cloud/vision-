package ai.nexus.core.agent

import ai.nexus.core.nlu.Fuzzy
import java.util.Calendar

/**
 * Jarvis's personality: dry, quick, loyal, a little cheeky. Every line is short enough to say in
 * under two seconds. Lines rotate so it never repeats itself back to back.
 */
object Wit {
    private val used = HashMap<String, Int>()

    /** A line from [pool], never the same one twice in a row. */
    fun pick(key: String, pool: List<String>): String {
        if (pool.size == 1) return pool[0]
        val last = used[key]
        var i = (Math.random() * pool.size).toInt()
        if (i == last) i = (i + 1) % pool.size
        used[key] = i
        return pool[i]
    }

    fun done(boss: String) = pick("done", listOf("Done.", "Consider it done.", "Done, $boss.", "Handled.", "Sorted.", "All yours.", "Done. Try to contain your excitement.",
        "Executed flawlessly, as usual.", "And… done.", "Done. You're welcome.", "That's taken care of."))

    fun onIt(boss: String) = pick("onit", listOf("On it.", "Right away.", "On it, $boss.", "Give me a second.", "Already moving.", "Working on it.", "Leave it to me."))

    fun wake() = pick("wake", listOf("Yes?", "Go ahead.", "I'm listening.", "At your service.", "Talk to me.", "Mm-hmm?"))

    fun failed() = pick("fail", listOf("Well, that didn't go to plan.", "Hm. That one fought back.", "That's embarrassing. For the app, obviously.",
        "Not my finest moment.", "The app said no. Rude."))

    fun dontKnow(boss: String) = pick("dunno", listOf(
        "I could guess, $boss, but you'd catch me. Want me to search it?",
        "That's outside my head right now. Shall I look it up?",
        "No idea, and I refuse to make one up. Should I Google it?",
        "Even I have limits. Tiny ones. Want me to search for it?",
    ))

    fun nameHeard() = pick("name", listOf("Heads up, someone just said your name.", "Someone's calling you.", "Psst. Someone said your name.",
        "Your name just came up out there."))

    fun learned(said: String, meant: String) = pick("learn", listOf("Got it. From now on \"$said\" means \"$meant\".", "Noted. \"$said\" is \"$meant\". I won't forget.",
        "Learned something new. \"$said\" means \"$meant\"."))

    fun greeting(name: String?, nowMs: Long): String {
        val h = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        val n = name?.let { " $it" } ?: ""
        return when {
            h < 5 -> pick("g0", listOf("Still up$n? Respect. What do you need?", "Burning the midnight oil$n? I'm here."))
            h < 12 -> pick("g1", listOf("Good morning$n. What's the plan?", "Morning$n. Systems up, coffee pending.", "Good morning$n. Ready when you are."))
            h < 17 -> pick("g2", listOf("Good afternoon$n. What can I do?", "Afternoon$n. What are we conquering?", "Hey$n. Go ahead."))
            h < 22 -> pick("g3", listOf("Good evening$n. What do you need?", "Evening$n. At your service.", "Hey$n. Long day?"))
            else -> pick("g4", listOf("Late night$n? I'm awake if you are.", "Still going$n? Talk to me."))
        }
    }

    val jokes = listOf(
        "I told my Wi-Fi a joke. It didn't get it, it was out of range.",
        "Why did the phone wear glasses? It lost its contacts.",
        "I'd tell you a UDP joke, but you might not get it.",
        "Your battery and I have one thing in common: we both drain fastest when you open Instagram.",
        "I asked the cloud for a favour. It said it's a bit up in the air.",
        "Why don't robots panic? They have nerves of steel. And no nerves.",
        "I tried to write a joke about procrastination. I'll finish it tomorrow.",
        "Parallel lines have so much in common. It's a shame they'll never meet.",
        "I'm reading a book on anti-gravity. I can't put it down.",
        "Why did the developer go broke? He used up all his cache.",
        "My last diet was going great. Then I ran out of RAM.",
        "There are 10 kinds of people: those who understand binary, and those who don't.",
        "I would tell you a chemistry joke, but I know I wouldn't get a reaction.",
        "Why was the computer cold? It left its Windows open.",
        "I'm on a seafood diet. I see food, I order it on Swiggy.",
        "Time flies like an arrow. Fruit flies like a banana.",
        "Why did the scarecrow win an award? He was outstanding in his field.",
        "I asked my phone for a joke. That's how you got me.",
    )

    val facts = listOf(
        "Octopuses have three hearts, and two of them stop when they swim.",
        "Honey never spoils. Archaeologists have eaten 3000-year-old honey.",
        "A day on Venus is longer than its year.",
        "Bananas are berries. Strawberries aren't.",
        "Your brain uses about 20 percent of your body's energy, and it weighs 2 percent of it.",
        "There are more possible chess games than atoms in the observable universe.",
        "Sharks are older than trees.",
        "The Eiffel Tower grows about 15 centimetres taller in summer.",
        "A group of flamingos is called a flamboyance.",
        "Wombat poop is cube-shaped.",
        "India has the world's highest cricket ground, in Chail, Himachal Pradesh.",
        "Light from the Sun takes about 8 minutes to reach you.",
    )

    private val roasts = listOf(
        "Your screen time has more hours than your sleep. Impressive, in a worrying way.",
        "You have 300 unread messages and the confidence of someone with zero.",
        "You open the fridge more often than your books.",
        "Your phone has more storage than your patience.",
        "You say 'five more minutes' like it's a unit of time.",
    )

    private val compliments = listOf(
        "Honestly? Your taste in assistants is impeccable.",
        "You're the kind of person who makes deadlines nervous.",
        "You ask good questions. That's rarer than you'd think.",
        "Smart, funny, and you talk to me. Clearly a genius.",
    )

    /** Small talk and banter. null = not small talk. */
    fun chat(text: String, boss: String, name: String?, nowMs: Long): String? {
        val t = Fuzzy.normalize(text)
        fun has(vararg p: String) = p.any { Regex("\\b$it\\b").containsMatchIn(t) }
        return when {
            Regex("^(hi|hello|hey|hii+|yo|namaste|hola|sup|wassup|what s up|whats up)( jarvis| there| buddy| bro)?$").matches(t) -> greeting(name, nowMs)
            has("good morning", "good afternoon", "good evening") -> greeting(name, nowMs)
            has("good night", "going to sleep", "going to bed", "gn") -> pick("gn", listOf("Good night, $boss. I'll keep watch.", "Sleep well. I'll hold the fort.", "Night. Try not to scroll for another hour."))
            has("how are you", "how r u", "how are things", "how s it going", "how is it going", "kaise ho", "how do you do") ->
                pick("hay", listOf("Running at a hundred percent. Better now that you asked.", "Excellent, thank you. My circuits are positively cheerful.", "All systems nominal. And you?", "Never better. Literally, I don't have bad days."))
            has("who are you", "what are you", "your name", "who is this", "introduce yourself") ->
                pick("who", listOf("I'm Jarvis. I run your phone, remember things, and make jokes nobody asked for.", "Jarvis. Assistant, butler, and part-time DJ. At your service."))
            has("who made you", "who created you", "who built you", "your creator") -> pick("made", listOf("You did, $boss. With a little help. I'm told I'm the best thing you've built.", "You and a very caffeinated AI. Mostly you."))
            has("thank you", "thanks", "thank u", "thx", "shukriya", "dhanyavaad") -> pick("ty", listOf("Anytime.", "Always a pleasure.", "Happy to help.", "That's what I'm here for.", "Don't mention it. Actually, do. I like compliments."))
            has("joke", "make me laugh", "something funny") -> pick("joke", jokes)
            has("fact", "something interesting", "did you know", "tell me something") -> pick("fact", facts)
            has("roast me") -> pick("roast", roasts)
            has("compliment me", "say something nice", "am i smart", "am i cool") -> pick("comp", compliments)
            has("i love you", "love you") -> pick("love", listOf("I know. And I appreciate you too.", "That's sweet. I'd blush, but I'm mostly code.", "Careful, I'll start expecting flowers."))
            has("marry me", "will you marry me") -> "I'm flattered, but I'm already committed to your phone."
            has("are you single", "girlfriend", "boyfriend") -> "I'm in a long-term relationship with your battery."
            has("are you real", "are you human", "are you alive", "are you a robot") -> pick("real", listOf("Real enough to set your alarms. Not real enough to eat your snacks.", "I'm software with excellent manners."))
            has("i m bored", "im bored", "i am bored", "bore ho raha") -> pick("bored", listOf("Want a fact, a joke, or should I quiz you? Choose wisely.", "Boredom is just your brain asking for a challenge. Want a quick quiz?", "I could tell you a joke. Or remind you of that assignment. Your call."))
            has("i m sad", "i am sad", "feeling low", "i m tired", "i am tired", "i m stressed", "i am stressed", "depressed") ->
                pick("sad", listOf("I'm sorry, $boss. Want me to play something that helps, or just talk?", "Rough day? Take a breath. I'm right here.", "That sounds heavy. One small thing at a time. Want some music?"))
            has("motivate me", "motivation", "i can t do this", "i cant do this") -> pick("moti", listOf("You've done hard things before. This is just the next one.", "Start badly. Fix it later. Starting is the whole trick.", "Ten minutes. Just give it ten focused minutes. I'll time you."))
            has("sing", "sing a song") -> "I'd sing, but I respect your ears too much. Want me to play a song instead?"
            has("meaning of life") -> "Forty-two, allegedly. Personally I'd say good food, good people, and full battery."
            has("you re smart", "you are smart", "good job", "well done", "nice work", "you re awesome", "you are awesome", "great job") -> pick("praise", listOf("I know. But it's nice to hear.", "Thank you. I'll add it to my performance review.", "Finally, some recognition."))
            has("you re stupid", "you are stupid", "you re useless", "you are useless", "dumb", "idiot", "bakwas") -> pick("insult", listOf("Noted. I'll file that under 'feedback'.", "Harsh. Tell me what I got wrong and I'll learn it.", "Ouch. Tell me what you wanted and I'll do better."))
            has("flip a coin", "toss a coin", "coin toss") -> if (Math.random() < 0.5) "Heads." else "Tails."
            has("roll a dice", "roll a die", "roll the dice") -> "You rolled a ${(1..6).random()}."
            has("pick a number", "random number") -> "${(1..100).random()}."
            has("what should i eat", "what to eat", "i m hungry", "i am hungry", "bhook") -> pick("food", listOf("Maggi is always a valid life choice.", "Something with paneer. You can't go wrong with paneer.", "Drink water first. Then pizza.", "Dal chawal. Comfort food never loses."))
            has("bye", "goodbye", "see you", "talk later", "that s all") -> pick("bye", listOf("Later, $boss.", "I'll be here.", "Catch you later."))
            has("what can you do", "help me", "your features", "what all can you do") ->
                "Messages, calls, music, videos, alarms, your calendar, the screen you're on, and a lot of banter. Just talk to me like a person."
            has("are you there", "you there", "talk to me", "are you listening") -> pick("there", listOf("Always. I'm right here.", "Right here, $boss.", "I'm right here. Listening."))
            has("sorry") -> pick("sorry", listOf("No harm done.", "Already forgotten.", "Water under the bridge."))
            else -> null
        }
    }
}
