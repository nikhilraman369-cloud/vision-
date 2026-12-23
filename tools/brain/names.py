"""Words people put into commands: apps, people, songs, places, buttons. Only names, used to teach the model grammar."""


def lines(s):
    return [x.strip() for x in s.replace("\n", ",").split(",") if x.strip()]


APPS = lines("""
whatsapp, youtube, youtube music, instagram, facebook, snapchat, telegram, twitter, x, reddit, linkedin, pinterest, spotify, netflix
amazon, prime video, amazon prime, hotstar, disney plus hotstar, jio hotstar, jio cinema, sony liv, zee5, mx player, vlc, gmail, google
chrome, google chrome, maps, google maps, play store, google play store, photos, google photos, gallery, camera, calculator, calendar
google calendar, clock, contacts, phone, messages, files, file manager, my files, settings, notes, google keep, keep notes, google drive
drive, google docs, docs, sheets, google sheets, slides, google meet, meet, zoom, teams, microsoft teams, slack, discord, skype, signal
messenger, threads, tinder, bumble, hinge, uber, ola, rapido, swiggy, zomato, blinkit, zepto, big basket, instamart, dunzo, flipkart
myntra, meesho, ajio, nykaa, tata cliq, snapdeal, olx, quikr, book my show, bookmyshow, make my trip, goibibo, redbus, irctc
irctc rail connect, where is my train, ixigo, airbnb, oyo, google translate, translate, google lens, lens, chatgpt, chat gpt, claude
gemini, perplexity, copilot, grok, deepseek, meta ai, character ai, poe, notion, evernote, trello, todoist, canva, picsart, snapseed
lightroom, inshot, capcut, kinemaster, vn, adobe scan, camscanner, adobe reader, acrobat, truecaller, jio saavn, gaana, wynk
apple music, amazon music, soundcloud, shazam, audible, kindle, wattpad, goodreads, duolingo, unacademy, physics wallah, vedantu
khan academy, udemy, coursera, google classroom, classroom, quora, medium, inshorts, daily hunt, times of india, ndtv, bbc news
cricbuzz, cricinfo, dream11, mpl, ludo king, candy crush, subway surfers, temple run, bgmi, battlegrounds mobile india, pubg
free fire, free fire max, call of duty, clash of clans, clash royale, minecraft, roblox, among us, genshin impact, chess, chess.com
hill climb racing, asphalt, real cricket, carrom pool, 8 ball pool, google fit, strava, cult fit, healthify me, headspace, calm
groww, zerodha, kite, upstox, cred, paytm, phonepe, google pay, gpay, digilocker, umang, my jio, jio, airtel, airtel thanks
tata play, sharechat, moj, josh, tiktok, twitch, github, stack overflow, termux, shareit, xender, quick share, whatsapp business
google news, news, google podcasts, pocket casts, weather, compass, recorder, voice recorder, fm radio, radio, magnifier, themes
theme store, app store, easy share, remote control, google home, alexa, smart life, mi home, boat hearables, noise fit, fitbit
samsung health, nord vpn, proton vpn, vpn, opera, brave, firefox, edge, duckduckgo, uc browser, outlook, yahoo mail, proton mail
anki, photomath, google earth, sky map, accuweather, naukri, indeed, internshala, upwork, urban company, just dial, no broker
magicbricks, cars24, tata neu, jiomart, dmart, licious, 1mg, pharmeasy, practo, netmeds, blinkist, sticky notes, reminders
task manager, music, video player, music player, email, mail, browser, the browser, dialer, tasks, wallet, health, bixby, office
word, excel, powerpoint, onenote, onedrive, dropbox, mega, scanner, qr scanner, launcher, lens camera, gcam, bereal, lemon8
clubhouse, koo, line, viber, wechat, kakaotalk, imo, botim, hike, flo, period tracker, water reminder, habit tracker, splitwise
money manager, walnut, spendee, google one, find my device, digital wellbeing, android auto, play games, google play games
""")

# What the recogniser writes when it hears them badly.
APP_SLIPS = {
    "whatsapp": ["whats app", "what's app", "whatsapp", "watsapp", "whatsap"], "youtube": ["you tube", "yt", "utube", "youtube"],
    "instagram": ["insta", "insta gram", "instagram"], "facebook": ["fb", "face book"], "snapchat": ["snap chat", "snap"],
    "play store": ["playstore", "play store", "the play store"], "youtube music": ["yt music", "you tube music", "youtube music"],
    "calculator": ["calc", "calculator"], "chatgpt": ["chat gpt", "chat g p t", "gpt"], "telegram": ["telegram", "tele gram"],
    "claude": ["claude", "cloud", "clawed", "claud"], "google maps": ["gmaps", "google map"], "hotstar": ["hot star"], "phonepe": ["phone pe", "phone pay"],
    "gmail": ["g mail", "gmail"], "linkedin": ["linked in"], "flipkart": ["flip kart"], "blinkit": ["blink it"], "spotify": ["spotify", "spot if i"],
}

MSGAPPS = lines("whatsapp, whatsapp, whatsapp, telegram, instagram, sms, messenger, signal, snapchat, insta, facebook, discord, text message, whats app, email, linkedin, teams, slack")
CALLAPPS = lines("whatsapp, whatsapp, telegram, google meet, meet, messenger, instagram, signal, teams, zoom, insta, snapchat")
MUSICAPPS = lines("spotify, spotify, youtube, youtube, youtube music, youtube music, yt music, jio saavn, gaana, wynk, apple music, amazon music, soundcloud, saavn, yt, you tube")
SEARCHAPPS = lines("""amazon, amazon, flipkart, flipkart, youtube, youtube, myntra, meesho, ajio, spotify, play store, maps, google maps, wikipedia, instagram
twitter, reddit, linkedin, pinterest, zomato, swiggy, blinkit, zepto, big basket, quora, imdb, netflix, hotstar, prime video, github, google, chrome
google images, google news, facebook, whatsapp, telegram, snapchat, nykaa, olx, insta, youtube music, settings, gmail, photos, gallery, files, contacts, ebay, medium, coursera, udemy""")
AIS = lines("chatgpt, chatgpt, chatgpt, gemini, gemini, claude, claude, perplexity, copilot, meta ai, grok, chat gpt, gpt, deepseek, cloud, claud")

FIRST = lines("""
rahul, priya, amit, neha, rohan, sneha, vikram, ananya, arjun, pooja, karan, kavya, aditya, ishita, nikhil, riya, siddharth, shreya
abhishek, anjali, manish, divya, suresh, deepika, rajesh, sunita, ankit, swati, varun, nisha, akash, megha, harsh, simran, gaurav, tanvi
yash, isha, mohit, kriti, sahil, aisha, ravi, preeti, vivek, payal, tarun, komal, naveen, ritu, ashish, sakshi, kunal, muskan, dev, tara
aryan, diya, ayush, khushi, shubham, mansi, tushar, nidhi, pankaj, jyoti, deepak, rekha, sanjay, meena, vijay, lata, anil, geeta, sunil
usha, ramesh, seema, mukesh, kiran, dinesh, asha, mahesh, radha, ganesh, lakshmi, krishna, sita, mohan, kamla, sohan, bharti, farhan, zoya
imran, sana, ayaan, fatima, salman, noor, kabir, meera, ishaan, avni, vihaan, saanvi, reyansh, aadhya, dhruv, kiara, om, pari, parth, trisha
rishabh, ankita, saurabh, garima, nitin, shalini, vishal, monika, hemant, pallavi, prateek, aarti, rohit, sonal, virat, anushka, hardik, natasha
jay, veer, ria, tina, sam, john, david, sarah, mike, emma, alex, chris, maria, daniel, sophia, james, olivia, ryan, jessica, kevin, lisa, tom
harpreet, gurpreet, jaspreet, manpreet, balwinder, sukhwinder, joseph, thomas, mathew, anu, manu, binu, sree, venkat, srinivas, padma, karthik
murali, selvam, tamil, bala, senthil, prabhu, vinod, pramod, ajay, abhay, akshay, chirag, darshan, jatin, lokesh, madhav, neeraj, piyush, puneet
raghav, sameer, tanmay, uday, vansh, yuvraj, zaid, bunty, bablu, pinky, chintu, guddu, raju, sonu, monu, golu, chotu, titu, babu, lucky, happy
""")
LAST = lines("""
sharma, verma, gupta, singh, kumar, patel, shah, mehta, reddy, nair, iyer, rao, das, bose, ghosh, banerjee, mukherjee, chatterjee, khan, ali
ahmed, sheikh, ansari, kapoor, khanna, malhotra, chopra, arora, bhatia, sethi, gill, sandhu, dhillon, yadav, mishra, pandey, tiwari, dubey, joshi
kulkarni, deshmukh, patil, jadhav, pawar, naidu, pillai, menon, george, fernandes, dsouza, jain, agarwal, bansal, mittal, goel, saxena, srivastava
tripathi, chauhan, rathore, thakur, rawat, negi, bisht, raman, krishnan, swamy, hegde, shetty, kamath, smith, johnson, brown
""")
KIN = lines("""
mom, mom, mom, dad, dad, mummy, papa, papa, maa, mother, father, my mom, my dad, bhai, bhaiya, didi, sister, brother, my brother, my sister, my wife, my husband
wife, husband, uncle, aunty, chacha, chachi, mama, mami, bua, masi, nana, nani, dada, dadi, grandma, grandpa, boss, my boss, babe, baby, jaan, love, hubby
bro, landlord, my landlord, the plumber, plumber, electrician, driver, my driver, maid, the maid, milkman, doctor, my doctor, the office, office, home, school
the electrician, tuition teacher, my teacher, my friend, best friend, bestie, gym trainer, roommate, my roommate, flatmate, manager, my manager, hr, reception
the bank, customer care, jio customer care, police, ambulance, delivery guy, the delivery boy, watchman, security, neighbour, cousin, granny, son, my son, daughter
""")
GROUPS = lines("""family group, the family group, college group, school friends, office group, the gang, cousins group, hostel boys, flat mates, team group
cricket group, project team, class group, the boys, girls group, trip group, society group, gym buddies, goa trip""")

SONGS = lines("""
kesariya, tum hi ho, channa mereya, raataan lambiyan, apna bana le, chaiyya chaiyya, kal ho naa ho, jai ho, senorita, gerua, kabira, ilahi
kun faya kun, nadaan parinde, agar tum saath ho, tera ban jaunga, bekhayali, kaise hua, shayad, hawayein, janam janam, zaalima, ae dil hai mushkil
bulleya, the breakup song, cutiepie, badtameez dil, balam pichkari, ghungroo, jhoome jo pathaan, besharam rang, chaleya, zinda banda, naatu naatu
oo antava, srivalli, pushpa pushpa, angaaron, tauba tauba, aaj ki raat, tum se, maan meri jaan, heeriye, softly, excuses, brown munde, insane
with you, summer high, elevated, lover, born to shine, goat, 295, so high, the last ride, levels, same beef, old skool, dil nu, ranjha, mann bharrya
qismat, filhaal, pasoori, tu jhoom, husn, choo lo, kasoor, co2, cold mess, baarishein, alag aasmaan, jo tum mere ho, gul, mishri, arz kiya hai
khat, tujhe kitna chahne lage, khairiyat, tum mile, tu jaane na, jeene laga hoon, pehla nasha, chura liya, lag ja gale, ajeeb dastan hai ye
kabhi kabhi, mere sapno ki rani, dum maro dum, gulabi aankhen, roop tera mastana, hum tere bin, sanam re, humdard, galliyan, teri mitti, kar har maidaan fateh
lakshya, zinda, chak de india, sultan, dangal, malhari, deewani mastani, ghoomar, nagada, dola re dola, dilbar, kala chashma, london thumakda, abhi toh party
shape of you, perfect, photograph, bad habits, shivers, thinking out loud, castle on the hill, blinding lights, starboy, save your tears, die for you, after hours
levitating, dont start now, new rules, houdini, believer, thunder, demons, radioactive, enemy, bones, bad liar, whatever it takes, counting stars, apologize
stay, baby, sorry, love yourself, peaches, ghost, let me love you, closer, something just like this, dont let me down, paris, roses, faded, alone, darkside
on my way, lily, despacito, taki taki, mi gente, senorita, havana, mocktail, dance monkey, someone you loved, before you go, bruises, hold me while you wait
watermelon sugar, as it was, sign of the times, adore you, bad guy, ocean eyes, lovely, birds of a feather, happier than ever, when the partys over
rolling in the deep, someone like you, hello, easy on me, set fire to the rain, skyfall, hymn for the weekend, yellow, fix you, the scientist, viva la vida, paradise
bohemian rhapsody, dont stop me now, we will rock you, another one bites the dust, hotel california, stairway to heaven, back in black, highway to hell
smells like teen spirit, come as you are, in the end, numb, crawling, what ive done, sweet child o mine, november rain, billie jean, beat it, smooth criminal, thriller
lose yourself, love the way you lie, not afraid, without me, mockingbird, rap god, gods plan, one dance, hotline bling, in my feelings, sicko mode, goosebumps
humble, not like us, luther, all the stars, love story, blank space, shake it off, anti hero, cruel summer, cardigan, fortnight, flowers, wrecking ball
party in the usa, espresso, please please please, good luck babe, thank you next, seven rings, side to side, call me maybe, wake me up, hey brother, the nights
waiting for love, titanium, without you, play hard, turn up the music, take me home country roads, take me to church, let it go, let her go, let me down slowly
message in a bottle, every breath you take, stop, dont stop believin, cant stop the feeling, stand by me, imagine, let it be, hey jude, here comes the sun
yesterday, all of me, say you wont let go, a thousand years, see you again, we dont talk anymore, attention, one call away, how long, wonderwall, creep
zombie, africa, take on me, never gonna give you up, gangnam style, dynamite, butter, boy with luv, seven, standing next to you, apt, pink venom, how you like that
heat waves, riptide, sunflower, circles, congratulations, rockstar, better now, night changes, story of my life, what makes you beautiful, drag me down
unholy, calm down, love nwantiti, rush, water, made you look, industry baby, old town road, montero, thats what i want, kill bill, snooze, good days
""")
ARTISTS = lines("""
arijit singh, shreya ghoshal, atif aslam, sonu nigam, kk, mohit chauhan, jubin nautiyal, darshan raval, armaan malik, neha kakkar, badshah, honey singh
yo yo honey singh, raftaar, divine, emiway, emiway bantai, king, mc stan, seedhe maut, krsna, karan aujla, diljit dosanjh, diljit, sidhu moose wala, ap dhillon
shubh, guru randhawa, b praak, jassie gill, ammy virk, satinder sartaaj, amrinder gill, prateek kuhad, anuv jain, the local train, when chai met toast, ritviz
nucleya, ar rahman, a r rahman, pritam, vishal shekhar, amit trivedi, anirudh, anirudh ravichander, sid sriram, yuvan shankar raja, ilaiyaraaja, devi sri prasad
kishore kumar, lata mangeshkar, mohammed rafi, rafi, mukesh, asha bhosle, rd burman, kumar sanu, udit narayan, alka yagnik, jagjit singh, ghulam ali
nusrat fateh ali khan, rahat fateh ali khan, coke studio, ed sheeran, taylor swift, the weeknd, drake, eminem, justin bieber, ariana grande, billie eilish
dua lipa, bruno mars, coldplay, imagine dragons, maroon 5, one direction, harry styles, zayn, shawn mendes, charlie puth, selena gomez, adele, sia, rihanna
beyonce, kanye west, kendrick lamar, travis scott, post malone, 21 savage, j cole, sza, olivia rodrigo, sabrina carpenter, lana del rey, the chainsmokers
alan walker, marshmello, martin garrix, david guetta, avicii, calvin harris, dj snake, tiesto, kygo, bts, blackpink, twice, newjeans, stray kids, jungkook
linkin park, metallica, ac dc, queen, nirvana, guns n roses, pink floyd, led zeppelin, the beatles, green day, arctic monkeys, twenty one pilots, one republic
hans zimmer, ludovico einaudi, mozart, beethoven, michael jackson, elvis presley, frank sinatra, bob marley, shakira, enrique iglesias, pitbull, akon, usher
""")
GENRES = lines("""
lofi, lo fi, jazz, rock, hip hop, rap, classical, old hindi, bollywood, punjabi, romantic, sad, party, workout, gym, relaxing, chill, sleep, focus, study
devotional, bhajan, sufi, ghazal, indie, pop, english, tamil, telugu, haryanvi, bhojpuri, edm, house, techno, metal, country, blues, reggae, k pop, instrumental
piano, guitar, meditation, morning, evening, road trip, wedding, dance, 90s, nineties, eighties, 2000s, love, heartbreak, monsoon, holi, diwali, garba, christmas
""")
MOVIES = lines("""
kabir singh, aashiqui 2, animal, pushpa, pushpa 2, jawan, pathaan, brahmastra, rockstar, tamasha, yeh jawaani hai deewani, ddlj, dilwale dulhania le jayenge
3 idiots, three idiots, dangal, sultan, kgf, rrr, bahubali, stree 2, gadar 2, rocky aur rani, jab we met, om shanti om, zindagi na milegi dobara, dil chahta hai
lagaan, swades, sholay, kantara, vikram, leo, jailer, devara, interstellar, inception, oppenheimer, the dark knight, avengers endgame, spider man, frozen
titanic, the lion king, harry potter, john wick, fast and furious, dune, joker, deadpool, moana, coco, la la land, top gun, avatar, the matrix, bhool bhulaiyaa 3
""")
CHANNELS = lines("""
carryminati, carry minati, mr beast, mrbeast, bhuvan bam, bb ki vines, ashish chanchlani, technical guruji, tech burner, trakin tech, sandeep maheshwari
khan sir, physics wallah, dhruv rathee, nitish rajput, think school, ranveer allahbadia, beer biceps, flying beast, sourav joshi, triggered insaan, fukra insaan
mythpat, total gaming, techno gamerz, dynamo gaming, scout, mortal, sharkshe, slayy point, tanmay bhat, samay raina, indias got latent, zakir khan, anubhav singh bassi
kapil sharma show, taarak mehta, cid, peppa pig, cocomelon, chuchu tv, motu patlu, doraemon, shinchan, tom and jerry, pokemon, naruto, one piece, demon slayer
pewdiepie, ishowspeed, speed, kai cenat, dude perfect, mark rober, veritasium, kurzgesagt, vsauce, mkbhd, marques brownlee, linus tech tips, gordon ramsay
hebbars kitchen, kabitas kitchen, nisha madhulika, sanjeev kapoor, village cooking channel, bharatz kitchen, yoga with adriene, ted talks, lex fridman, joe rogan
""")
TOPICS = lines("""
cooking videos, funny videos, cat videos, dog videos, cricket highlights, football highlights, ind vs aus highlights, india vs pakistan match, ipl highlights
workout videos, home workout, yoga for beginners, guitar lessons, piano tutorial, english speaking course, excel tutorial, python tutorial, video editing tutorial
minecraft gameplay, bgmi gameplay, gta 5 gameplay, free fire gameplay, phone reviews, iphone review, car reviews, unboxing videos, travel vlogs, food vlogs
street food, asmr, podcasts, motivational videos, magic tricks, stand up comedy, comedy videos, kids songs, nursery rhymes, cartoons, documentaries
space documentary, nature sounds, rain sounds, white noise, meditation music, live news, aaj tak live, ndtv live, stock market news, makeup tutorial, hair style
drawing tutorial, how to draw, dance tutorial, garba steps, maths class 10, physics lectures, chemistry class 12, jee preparation, neet biology, upsc strategy
""")
THINGS = lines("""
headphones, wireless earbuds, bluetooth speaker, phone cover, iphone cover, phone case, charger, type c cable, power bank, smart watch, running shoes, sports shoes
white sneakers, black shoes, sandals, slippers, kurta, red kurta, saree, jeans, black jeans, t shirts, oversized t shirts, hoodie, jacket, winter jacket, formal shirt
dress, lehenga, watch, sunglasses, backpack, laptop bag, school bag, wallet, perfume, face wash, sunscreen, shampoo, hair oil, trimmer, hair dryer, makeup kit
laptop, gaming laptop, laptops under 50000, phones under 20000, best phones under 30000, iphone 15, iphone 16, samsung s24, oneplus 13, iqoo z9, tablet, ipad
mouse, wireless mouse, keyboard, mechanical keyboard, monitor, gaming chair, study table, office chair, bed sheets, pillow, curtains, water bottle, lunch box
mixer grinder, pressure cooker, air fryer, induction stove, kettle, toaster, fan, air cooler, air conditioner, fridge, washing machine, tv, 43 inch tv, led bulbs
milk, bread, eggs, paneer, rice, atta, sugar, cooking oil, vegetables, fruits, bananas, chips, cold drink, ice cream, chocolates, biscuits, maggi, coffee, green tea
protein powder, whey protein, dumbbells, yoga mat, cricket bat, football, badminton racket, cycle, helmet, books, novels, atomic habits, rich dad poor dad, notebook, pens
pizza, burger, biryani, momos, pasta, dosa, sandwich, noodles, fried rice, butter chicken, paneer tikka, rolls, ice cream near me, cake, birthday cake
gift for mom, gift for girlfriend, birthday gifts, diwali decorations, rakhi, christmas tree, toys, remote control car, lego, puzzle, board games, baby clothes, diapers
hotels in goa, flights to mumbai, trains to delhi, jobs in bangalore, internships, memes, wallpapers, recipes, quotes, sunset pictures, lofi music, new songs, hindi movies
action movies, horror movies, web series, thriller series, korean drama, anime, comedy shows, new movies, trending songs, rahul, priya, my order, battery, dark mode, wifi
""")
PLACES = lines("""
india gate, red fort, connaught place, cp, chandni chowk, saket, noida, noida sector 18, sector 62, gurgaon, cyber hub, cyber city, dwarka, rohini, karol bagh, lajpat nagar
hauz khas, lodhi garden, qutub minar, akshardham, taj mahal, agra, jaipur, hawa mahal, amer fort, udaipur, jodhpur, mumbai, bandra, andheri, juhu beach, marine drive
gateway of india, colaba, powai, thane, navi mumbai, pune, koregaon park, hinjewadi, lonavala, nashik, bangalore, koramangala, indiranagar, whitefield, electronic city
mg road, hsr layout, hyderabad, hitech city, charminar, gachibowli, banjara hills, chennai, t nagar, marina beach, adyar, kolkata, park street, howrah bridge, salt lake
ahmedabad, surat, vadodara, goa, baga beach, panjim, kochi, trivandrum, munnar, ooty, coorg, mysore, shimla, manali, dharamshala, rishikesh, haridwar, dehradun, mussoorie
nainital, chandigarh, sukhna lake, amritsar, golden temple, ludhiana, lucknow, kanpur, varanasi, prayagraj, patna, ranchi, bhopal, indore, nagpur, raipur, bhubaneswar, puri
guwahati, shillong, gangtok, darjeeling, srinagar, leh, kedarnath, vaishno devi, tirupati, phoenix mall, select city walk, dlf mall, lulu mall, orion mall, forum mall, inorbit mall
london, paris, new york, dubai, singapore, tokyo, sydney, bali, bangkok, times square, central park, eiffel tower, heathrow
rajiv chowk metro station, hauz khas metro, new delhi railway station, mumbai central, bangalore airport, terminal 3, t3, igi airport, kempegowda airport, majestic bus stand
aiims, apollo hospital, fortis hospital, max hospital, delhi university, iit delhi, iit bombay, dps school, st xaviers college, the high court, passport office
big bazaar, reliance fresh, decathlon, ikea, dmart, croma, starbucks, mcdonalds, dominos, haldirams, barista, cafe coffee day, pvr, inox
""")
MYPLACES = lines("""home, home, work, my home, my house, the office, office, my office, the airport, airport, the railway station, railway station, the station, the bus stand
the metro station, my college, college, school, the gym, my gym, the hospital, the mall, the market, the nearest metro station, the nearest petrol pump, rahuls house
moms place, my parents house, the bank, the park, the temple, the stadium, the hotel, my hotel, city centre, downtown, the beach, the clinic""")
NEARBY = lines("""
petrol pump, petrol pumps, gas station, atm, atms, hospital, hospitals, pharmacy, medical store, chemist, restaurant, restaurants, cafe, cafes, coffee shop, coffee shops
hotel, hotels, park, parks, gym, gyms, metro station, bus stop, railway station, police station, bank, grocery store, supermarket, mall, shopping mall, movie theatre, cinema hall
salon, barber shop, laundry, bakery, sweet shop, ice cream shop, pizza place, dhaba, bar, pub, temple, mosque, church, gurudwara, school, parking, ev charging station
charging station, car wash, mechanic, puncture shop, tyre shop, post office, courier office, dentist, clinic, doctor, vet, pet shop, stationery shop, hardware store, book shop
library, swimming pool, playground, tourist places, places to eat, places to visit, good restaurants, italian restaurants, chinese food, south indian food, street food
veg restaurants, cheap hotels, public toilet, washroom, mobile repair shop, electronics store, furniture store, flower shop, juice shop, chai stall, tea stall, biryani place
""")

BUTTONS = lines("""
login, log in, sign in, sign up, sign out, log out, logout, continue, next, skip, done, ok, okay, cancel, save, allow, deny, dont allow, while using the app, only this time
accept, agree, i agree, decline, confirm, submit, apply, add, add to cart, buy now, remove, delete, edit, share, copy link, more, more options, menu, three dots, back arrow, close
cross, settings, profile, my profile, account, home, home tab, search, search bar, search icon, explore, reels, shorts, stories, story, status, status tab, updates, chats, calls, calls tab
communities, camera, camera icon, gallery, attach, attachment, send, send button, record, mic, mic icon, video, call, video call icon, new chat, new message, new group, inbox, sent, drafts
starred, trash, spam, primary, promotions, compose, notifications, bell icon, messages, requests, friends, marketplace, groups, watch, library, your library, liked songs, playlists, albums
artists, podcasts, downloads, history, watch later, subscriptions, trending, music, gaming, live, comments, description, show more, see more, view all, see all, filter, sort, sort by
price low to high, size, color, wishlist, cart, checkout, orders, my orders, track order, help, support, contact us, about, faq, terms, privacy policy, language, english, hindi, dark theme
light theme, wifi, bluetooth, display, battery, sound, storage, security, privacy, apps, permissions, notifications settings, default apps, refresh, retry, try again, install, update, open
uninstall, get started, start, stop, play, pause, resume, restart, new game, single player, multiplayer, easy, hard, level 1, yes, no, not now, later, remind me later, never, turn on, turn off
enable, disable, connect, disconnect, forget, scan, pair, add account, switch account, create account, forgot password, resend, verify, my account, wallet, offers, coupons, rewards
photos, videos, documents, audio, location, contact, poll, document, stickers, gif, emoji, quality, 1080p, 720p, speed, captions, autoplay, loop, pin, unpin, mute, archive, block, report
new tab, incognito tab, bookmarks, desktop site, translate, find in page, print, zoom in, day, week, month, today, create, create post, post, post it, publish, upload, go live, text, background
""")
FLIPS = lines("""
autoplay, hd, notifications, read receipts, last seen, captions, subtitles, dark theme, vibration, backup, auto update, remember me, keep me signed in, two factor, face unlock, fingerprint unlock
touch sounds, screen lock sound, private account, activity status, data saver mode, high quality, download over wifi only, auto play, ambient mode, show previews, chat backup, media visibility
smart reply, spell check, grid lines, hdr, timer, night sight, watermark, location tags, usb debugging, unknown sources, developer options, wifi calling, volte, call waiting, caller id
""")

SETTINGS = lines("""
wifi, wifi, wifi, wi-fi, wi fi, wireless, bluetooth, bluetooth, bluetooth, mobile data, mobile data, data, the internet, internet, cellular data, 4g, 5g
airplane mode, aeroplane mode, flight mode, hotspot, hotspot, mobile hotspot, personal hotspot, wifi hotspot, tethering, location, gps, location services, nfc
torch, torch, flashlight, flashlight, flash, the flash light, flash light, do not disturb, dnd, do not disturb mode, focus mode, auto rotate, auto rotation, screen rotation
dark mode, dark mode, dark theme, night mode, battery saver, power saving mode, power saver, low power mode, battery saver mode, eye comfort, eye protection, night light
blue light filter, reading mode, auto brightness, adaptive brightness, always on display, sync, auto sync, data saver, haptics, haptic feedback
""")
LIGHT = lines("light, lights, light, torch light, flash light")
PAGES = lines("""
wifi, bluetooth, network, mobile network, sim, sim card, display, screen, brightness, sound, sounds, ringtone, notification, notifications, apps, app, battery, storage, memory
security, lock screen, fingerprint, face unlock, privacy, permissions, location, accessibility, developer options, developer, about phone, date and time, language, keyboard
accounts, google, nfc, data usage, wallpaper, wallpapers, themes, home screen, default apps, vpn, system update, software update, cast, screen mirroring, system, hotspot, vibration
battery usage, font size, phone storage, app permissions, volume, audio, theme, connected devices, internet, password and security, launcher, system
""")
STREAMS = lines("media, music, ring, ringtone, ringer, alarm, call, notification, video, phone, media, ring, alarm, notifications, in call")
LANGS = lines("""hindi, hindi, english, marathi, tamil, telugu, kannada, malayalam, bengali, gujarati, punjabi, urdu, spanish, french, german, japanese, chinese, korean, arabic, russian
italian, portuguese, nepali, sanskrit, odia, dutch, turkish, thai, mandarin, bangla, latin, greek, swedish""")
DEVICES = lines("""my earbuds, my headphones, my earphones, my speaker, boat airdopes, boat rockerz, airpods, my airpods, galaxy buds, jbl speaker, jbl, sony headphones, noise buds, my watch, my smartwatch
oneplus buds, realme buds, mi speaker, car bluetooth, my car, the car, nothing ear, boat stone, marshall speaker, my laptop, iqoo tws, vivo tws, the tv, soundbar, my buds, the speaker, ptron, boult audio, the headset""")
NETWORKS = lines("""home wifi, airtel xstream, jio fiber, office network, tp link, guest wifi, cafe wifi, my home network, hostel wifi, act fibernet, dlink, airport wifi, library network, rahuls hotspot""")
MODES = lines("bike, car, bus, metro, train, foot, walking, cycle, motorcycle, public transport, scooter, auto, transit, road")
CABS = lines("uber, uber, ola, ola, rapido, in drive, namma yatri, blusmart")
WORDS = lines("""serendipity, ubiquitous, ephemeral, procrastinate, eloquent, resilient, ambiguous, pragmatic, nostalgia, empathy, sarcasm, irony, gratitude, integrity, inflation, recession, entropy
photosynthesis, metaphor, paradox, altruism, narcissist, cynical, stoic, melancholy, euphoria, petrichor, wanderlust, epiphany, diligent, meticulous, tenacious, candid, mundane, obsolete, redundant
subtle, arbitrary, inevitable, plausible, feasible, albeit, hence, thereby, whereas, mitigate, exacerbate, alleviate, scrutinize, acquiesce, benevolent, cacophony, debacle, enigma, facade, gregarious""")
PEOPLE = lines("""virat kohli, sachin tendulkar, ms dhoni, rohit sharma, narendra modi, elon musk, bill gates, steve jobs, jeff bezos, mark zuckerberg, ratan tata, mukesh ambani, shah rukh khan, salman khan
amitabh bachchan, deepika padukone, alia bhatt, ranbir kapoor, tom cruise, leonardo dicaprio, cristiano ronaldo, lionel messi, neymar, mbappe, albert einstein, isaac newton, nikola tesla
mahatma gandhi, nelson mandela, abdul kalam, bhagat singh, shivaji maharaj, akbar, napoleon, cleopatra, taylor swift, donald trump, barack obama, sundar pichai, satya nadella, hrithik roshan""")
COUNTRIES = lines("""india, australia, japan, france, germany, brazil, canada, china, russia, italy, spain, nepal, sri lanka, pakistan, bangladesh, egypt, south africa, kenya, mexico, argentina, turkey, iran
indonesia, thailand, vietnam, south korea, new zealand, switzerland, sweden, norway, finland, the netherlands, belgium, portugal, greece, the usa, america, the uk, england, saudi arabia, uae""")
