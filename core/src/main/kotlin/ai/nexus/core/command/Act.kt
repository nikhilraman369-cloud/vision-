package ai.nexus.core.command

/** What kind of thing an action is; decides its icon and colour. */
enum class Cat(val title: String, val blurb: String) {
    APPS("Apps & navigation", "Open, close and move between apps and screens."),
    SCREEN("Touch & typing", "Everything your thumb does on the screen: tap, scroll, swipe, type."),
    CALLS("Calls", "Call anyone, answer, hang up, speaker."),
    MESSAGES("Messages", "WhatsApp, SMS and email, sent for you."),
    MEDIA("Music & video", "Play anything, control playback and volume."),
    CAMERA("Camera & photos", "Photos, selfies, videos, screen recording."),
    SETTINGS("Settings & toggles", "Wi-Fi, Bluetooth, data, torch, brightness, sound modes and every settings page."),
    CLOCK("Alarms, timers & reminders", "Alarms, timers, stopwatch, reminders and calendar."),
    MAPS("Maps & travel", "Navigation, places nearby, cabs."),
    WEB("Search & answers", "Search anywhere, quick answers, maths, translation, weather."),
    TOOLS("Notes & sharing", "Notes, lists, downloads and sharing."),
    INFO("Quick info", "Time, date and battery, shown on screen."),
    META("Jarvis itself", "Cancel, repeat, undo and help."),
}

/** Everything Jarvis can do. Each act has one place in the [Executor][ai.nexus.core.exec.Executor]. */
enum class Act(val cat: Cat) {
    // Apps & navigation
    OPEN_APP(Cat.APPS), CLOSE_APP(Cat.APPS), CLOSE_CURRENT(Cat.APPS), CLOSE_ALL(Cat.APPS), HOME(Cat.APPS), BACK(Cat.APPS),
    RECENTS(Cat.APPS), LAST_APP(Cat.APPS), NOTIFICATIONS(Cat.APPS), QUICK_SETTINGS(Cat.APPS), CLOSE_PANEL(Cat.APPS),
    CLEAR_NOTIFICATIONS(Cat.APPS), LOCK(Cat.APPS), SCREENSHOT(Cat.APPS), POWER_MENU(Cat.APPS), SPLIT_SCREEN(Cat.APPS),
    APP_INFO(Cat.APPS), UNINSTALL(Cat.APPS), STORE(Cat.APPS),

    // Touch & typing
    SCROLL(Cat.SCREEN), SCROLL_EDGE(Cat.SCREEN), SWIPE(Cat.SCREEN), TAP(Cat.SCREEN), TAP_NTH(Cat.SCREEN), TAP_NUMBER(Cat.SCREEN),
    LONG_PRESS(Cat.SCREEN), DOUBLE_TAP(Cat.SCREEN), SHOW_NUMBERS(Cat.SCREEN), HIDE_NUMBERS(Cat.SCREEN), TYPE(Cat.SCREEN),
    CLEAR_TEXT(Cat.SCREEN), DELETE_WORD(Cat.SCREEN), SELECT_ALL(Cat.SCREEN), COPY(Cat.SCREEN), PASTE(Cat.SCREEN), CUT(Cat.SCREEN),
    ENTER(Cat.SCREEN), SEND_NOW(Cat.SCREEN), ZOOM(Cat.SCREEN), REFRESH(Cat.SCREEN), TOGGLE_LABEL(Cat.SCREEN), NEXT_ITEM(Cat.SCREEN), PREV_ITEM(Cat.SCREEN),
    BUTTON(Cat.SCREEN), COMMENT(Cat.SCREEN),

    // Calls
    CALL(Cat.CALLS), CALL_SPEAKER(Cat.CALLS), WA_CALL(Cat.CALLS), VIDEO_CALL(Cat.CALLS), REDIAL(Cat.CALLS), CALL_BACK(Cat.CALLS),
    ANSWER(Cat.CALLS), REJECT(Cat.CALLS), HANG_UP(Cat.CALLS), SPEAKER(Cat.CALLS), MIC(Cat.CALLS), DIALER(Cat.CALLS), CALL_LOG(Cat.CALLS),

    // Messages
    MESSAGE(Cat.MESSAGES), OPEN_CHAT(Cat.MESSAGES), REPLY(Cat.MESSAGES), REPLY_TO(Cat.MESSAGES), SEND_PHOTO(Cat.MESSAGES),
    SEND_LOCATION(Cat.MESSAGES), EMAIL(Cat.MESSAGES), SHOW_MESSAGES(Cat.MESSAGES), OPEN_NOTICE(Cat.MESSAGES),

    // Music & video
    PLAY(Cat.MEDIA), RESUME(Cat.MEDIA), PAUSE(Cat.MEDIA), STOP(Cat.MEDIA), NEXT(Cat.MEDIA), PREVIOUS(Cat.MEDIA),
    NEXT_TRACK(Cat.MEDIA), PREV_TRACK(Cat.MEDIA), RESTART_TRACK(Cat.MEDIA), SEEK_FWD(Cat.MEDIA), SEEK_BACK(Cat.MEDIA),
    SHUFFLE(Cat.MEDIA), REPEAT(Cat.MEDIA), NOW_PLAYING(Cat.MEDIA), VOLUME(Cat.MEDIA), MUTE(Cat.MEDIA), UNMUTE(Cat.MEDIA),

    // Camera & photos
    PHOTO(Cat.CAMERA), SELFIE(Cat.CAMERA), VIDEO(Cat.CAMERA), SCREEN_RECORD(Cat.CAMERA), SCAN(Cat.CAMERA), PHOTOS(Cat.CAMERA),
    LAST_PHOTO(Cat.CAMERA),

    // Settings & toggles
    TOGGLE(Cat.SETTINGS), RINGER(Cat.SETTINGS), BRIGHTNESS(Cat.SETTINGS), SCREEN_TIMEOUT(Cat.SETTINGS), SETTINGS_PAGE(Cat.SETTINGS),
    CONNECT_BT(Cat.SETTINGS), CONNECT_WIFI(Cat.SETTINGS), ROTATE(Cat.SETTINGS),

    // Alarms, timers & reminders
    ALARM(Cat.CLOCK), TIMER(Cat.CLOCK), STOPWATCH(Cat.CLOCK), SHOW_ALARMS(Cat.CLOCK), SHOW_TIMERS(Cat.CLOCK),
    DISMISS_ALARM(Cat.CLOCK), SNOOZE(Cat.CLOCK), CANCEL_TIMER(Cat.CLOCK), REMINDER(Cat.CLOCK), LATER(Cat.CLOCK), EVENT(Cat.CLOCK), CALENDAR(Cat.CLOCK),

    // Maps & travel
    NAVIGATE(Cat.MAPS), MAP_SEARCH(Cat.MAPS), NEARBY(Cat.MAPS), WHERE_AM_I(Cat.MAPS), CAB(Cat.MAPS), TRAFFIC(Cat.MAPS),

    // Search & answers
    SEARCH(Cat.WEB), GOOGLE(Cat.WEB), SITE_SEARCH(Cat.WEB), OPEN_URL(Cat.WEB), TRANSLATE(Cat.WEB), CALC(Cat.WEB),
    WEATHER(Cat.WEB), NEWS(Cat.WEB), DEFINE(Cat.WEB), ASK_AI(Cat.WEB),

    // Notes & sharing
    NOTE(Cat.TOOLS), SHOW_NOTES(Cat.TOOLS), DOWNLOADS(Cat.TOOLS), SHARE(Cat.TOOLS),

    // Quick info
    TIME(Cat.INFO), DATE(Cat.INFO), BATTERY(Cat.INFO), STATUS(Cat.INFO), STORAGE(Cat.INFO),

    // Jarvis itself
    CANCEL(Cat.META), HELP(Cat.META), AGAIN(Cat.META), UNDO(Cat.META),

    /** Money, banking, passwords and codes: understood on purpose, then refused. */
    REFUSE(Cat.META),

    /** Small talk, or half a sentence: there is nothing to do. */
    NOTHING(Cat.META),

    /** None of the others: tap it on screen if it is there, open it if it is an app, else search it. */
    ANYTHING(Cat.META),
}
