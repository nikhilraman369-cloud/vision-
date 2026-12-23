"""Free text people dictate: messages, things to type, questions, reminders, notes. Written for training only."""


def rows(s):
    return [x.strip() for x in s.strip().split("\n") if x.strip()]


MESSAGES = rows("""
hi
hey
hello
hello how are you
hey what's up
good morning
good night
good evening
happy birthday
happy birthday have a great year ahead
happy anniversary
happy diwali
congratulations
congrats on the new job
thank you
thanks a lot
thank you so much for everything
sorry
i'm so sorry
sorry i missed your call
okay
ok
ok done
yes
no
sure
sounds good
no problem
i'm on my way
on my way
i'm coming
i'm coming home
i'm leaving now
i just left
i'm outside
i'm here
i reached
i have reached
i reached home
reached safely
reached the station
i'll be late
i will be late today
i'll be there in ten minutes
i'll be there by seven
i'll be ten minutes late
running late sorry
i'm running late start without me
i'm stuck in traffic
i am stuck in a meeting
i'm in a meeting
in a meeting will call later
can't talk right now
can't talk now call you later
i'll call you later
i will call you back
i'll call you in five minutes
call me
call me back
call me when you're free
call me when you get this
call me when you reach
please call me
please call me back
call me asap
text me when you reach home
message me when you're done
let me know
let me know when you're free
let me know if you need anything
where are you
where are you right now
where r u
are you home
are you coming
are you free
are you free tonight
are you free this weekend
are you there
are you awake
when are you coming
when will you reach
when is the exam
what time is the meeting
what time should i come
what are you doing
what are you doing tonight
what's the plan
what is the plan for tomorrow
what do you want for dinner
what should i bring
did you eat
have you eaten
did you reach
did you get the tickets
did you finish the assignment
did you see the match
did you watch the new episode
how are you
how was your day
how was the exam
how was the movie
how is everyone at home
how much was it
who is coming tonight
who won
why aren't you picking up
why are you not replying
can you come early
can you pick me up
can you pick me up from the station
can you send me the notes
can you send me the file
can you call me
can you lend me your charger
can we meet tomorrow
can we talk
can we reschedule to friday
could you please check the mail
do you want to come with us
do you need anything from the market
do you want coffee
don't wait for me
don't forget the keys
don't worry about it
don't be late
don't tell anyone
please bring milk
please get some bread and eggs
bring some snacks and cold drinks
buy vegetables on the way
get two packets of milk and some bread
please send me the address
send me your location
send me the photos from yesterday
send me the link
open the door
open the door i'm outside
turn off the gas
turn off the lights before you leave
play the video i sent
wake me up at six
wake up
check your email
check the group
check this out
look at this
listen to this song
close the window it's going to rain
stop calling me
stop it
go to sleep
go without me
go home and rest
take care
take care and get some rest
take your medicine on time
take an umbrella it is raining
see you
see you soon
see you tomorrow
see you at eight
see you at the cafe
meet me at the gate
meet me at five near the metro
meet me outside the mall at six
i miss you
i love you
love you too
i'm hungry
i'm bored
i'm tired going to sleep
i'm at home
i'm at the gym
i'm at the office till seven
i'm at the airport
i'm driving
i'm driving will call you when i reach
i'm not feeling well
i am not coming today
i can't come today
i can't make it tonight
i won't be able to come tomorrow
i need your help
i need to talk to you
i need the report by evening
i'll take care of it
i'll do it tomorrow
i'll bring the cake
i'll pay you back tomorrow
i got the job
i got the tickets
i passed the exam
i finished the work
i forgot my wallet at your place
i lost my keys
i have sent the file
i sent you an email
i have a doctor's appointment at four
i want to go home
i want to talk about yesterday
i think we should leave early
i think it's going to rain
it's raining here
it's urgent
it was great meeting you
it is my turn to cook tonight
the meeting is at five
the meeting is postponed to monday
the meeting got cancelled
the match starts at seven
the movie starts at nine
the train is late
the train is two hours late
the food was amazing
the package has arrived
the class is cancelled today
the party is at my place
the code is not working
the car is parked in the basement
the keys are under the mat
the doctor said everything is fine
my phone is about to die
my phone was on silent
my battery is low
my flight lands at six
my flight is delayed
my exam went well
dinner is ready
dinner at eight
lunch at one
lunch tomorrow
coffee at five
movie tonight
we are leaving
we are waiting for you
we are at the restaurant
we are out of milk
we need to talk
we should meet sometime
we won
we will meet at the station and go together
we are going to the beach and you should come too
she is asking about you
he is not picking up
they are here
they cancelled the show
there is a party at my place on saturday
there's no water in the building
there is some food in the fridge
this is my new number
this is so funny
that was awesome
that sounds great
just landed
just reached office
just woke up
almost there
almost done
done with work
leaving in five minutes
back in ten minutes
be there soon
wait for me
wait for five minutes i'm parking the car
give me ten minutes
give me a call when you can
get well soon
all the best
all the best for your exam
best of luck
good luck
have a safe flight
have a great trip
have fun
enjoy your day
no i am busy today
no i can't
yes i'm coming
yes let's do it
yes i will bring it
maybe later
not today
next week works for me
tomorrow at nine
let's meet at six
let's go for a movie tonight
let's go to the gym
let's have dinner together
let's play cricket at five
let's leave at seven sharp
let's order pizza
the wifi password is on the fridge
the plan is on
the plan is cancelled
the electricity is gone
the house is on the second floor next to the bakery
please turn on the geyser
please water the plants
please feed the dog and lock the door
please check the oven and turn it off
mom is asking when you will come
dad said yes
tell mom i'll be late
tell everyone to come by eight
ask her about the tickets
remind me about the keys tomorrow
i'll be home by nine and we can have dinner together
i finished work and i am heading home
i'm at the station and the train is late
i bought the tickets and booked the hotel
i will reach at six and call you from there
you should try the new cafe and tell me how it is
come early and bring your laptop
come fast
come to my place
come online
hurry up
no worries take your time
okay i will do that
okay see you then
main aa raha hoon
main aa rahi hoon
main ghar pe hoon
main pahunch gaya
main pahunch gayi
main nikal gaya hoon
main late ho jaunga
main late ho jaungi
main thodi der mein aata hoon
main office mein hoon
main raste mein hoon
main busy hoon baad mein call karta hoon
main kal aaunga
mujhe late ho jayega
mujhe call karo
mujhe bhi bata dena
mujhe ghar jana hai
kahan ho
kahan ho tum
kahan hai tu
kaha ho yaar
kab aa rahe ho
kab tak aaoge
kab milna hai
kya kar rahe ho
kya kar raha hai
kya haal hai
kya scene hai
kya plan hai aaj ka
kaise ho
kaisa hai
khana kha liya
khana kha liya kya
khana ready hai
ghar aa jao
ghar pahunch ke call karna
jaldi aao
jaldi aa
thoda wait karo
paanch minute ruk
paanch minute mein aata hoon
ruk main aa raha hoon
kal milte hain
kal subah milte hain
kal chutti hai
aaj nahi aa paunga
aaj mat aana
aaj match hai aa jao
aate waqt doodh le aana
doodh aur bread le aana
sabzi le aana
phone uthao
phone kyun nahi utha rahe
paise bhej diye
notes bhej de
photo bhej de
location bhejo
bahar aao
neeche aa jao
neeche khada hoon
darwaza kholo
sab theek hai
theek hai
theek hai kal milte hain
haan bhai
haan main aa raha hoon
nahi yaar aaj nahi
so gaye kya
uth ja bhai
subah jaldi uthna hai
exam kaisa gaya
result aa gaya kya
bhai help chahiye
bhai kal ka plan pakka hai
happy birthday bhai party kab de raha hai
aur batao kya chal raha hai
gaadi leke aana
chai peene chalein
cricket khelne chalein
movie dekhne chalein
tum log nikal jao main baad mein aaunga
mera phone band hone wala hai
network nahi hai yahan
train late hai
baarish ho rahi hai
""")

PROMPTS = rows("""
how to make cake
how to make a chocolate cake
how to make tea
how to cook rice
how to boil an egg
how to make pasta at home
how to make biryani
how to lose weight
how to gain muscle
how to sleep better
how to wake up early
how to learn english
how to learn python in a month
how to start a business
how to invest money
how to save money
how to write a resume
how to write a cover letter
how to prepare for an interview
how to crack upsc
how to focus while studying
how to get rid of acne
how to fix a leaking tap
how to tie a tie
how to grow tomatoes
how to edit videos
how to make money online
how do airplanes fly
how does a car engine work
how does the stock market work
how does bluetooth work
how many planets are there
how far is the moon
how old is the universe
what is the capital of france
what is machine learning
what is quantum computing
what is inflation
what is the meaning of life
what is the difference between ram and rom
what is the best way to learn guitar
what should i cook tonight
what should i eat for breakfast
what should i wear to a wedding
what are the symptoms of dengue
what are some good books to read
what happened in 1947
what can i do this weekend
which phone should i buy
which is the best laptop under 60000
which language should i learn first
why is the sky blue
why do cats purr
why do we dream
who invented the telephone
who was the first person on the moon
when did world war two end
where is mount everest
where should i travel in december
is coffee bad for you
is it safe to drink tap water
can dogs eat chocolate
should i learn java or python
write a poem about rain
write a poem about the sea
write a short story about a dragon
write a birthday wish for my sister
write a leave application for two days
write an email to my boss asking for a day off
write a caption for my instagram photo
write a speech on teachers day
write an essay on climate change
write a python program to add two numbers
write a love letter
write a resume for a fresher
write a good morning message
write me a haiku
give me a workout plan
give me a diet plan for a week
give me five startup ideas
give me a recipe for paneer butter masala
give me ten baby names
give me tips to improve my handwriting
give me a study schedule
give me a packing list for goa
plan a trip to manali for three days
plan a surprise party
plan my week
explain gravity in simple words
explain black holes like i'm five
explain blockchain
explain the theory of relativity
explain photosynthesis
summarize the book atomic habits
summarise the french revolution
translate good morning to japanese
translate this into hindi
tell me a joke
tell me a story
tell me a fun fact
tell me about the roman empire
tell me something interesting
suggest a good movie
suggest some names for my dog
suggest a gift for my mom
suggest movies like inception
make a list of vegetables
make a grocery list for a week
make a budget for 30000 rupees
create a logo idea for a cafe
create a weekly timetable
compare iphone and android
fix my grammar
check my english
correct this sentence
help me with my homework
help me write a letter
help me prepare for my maths exam
solve x square plus 2 x equals 8
recommend some songs
recipe for butter chicken
recipe of dal makhani
best places to visit in kerala
best exercises for abs
benefits of green tea
difference between cement and concrete
pros and cons of electric cars
ten facts about space
five habits of successful people
history of india
ideas for a birthday party
interview questions for a data analyst
make a cake recipe without eggs and explain each step
write a story about a boy and his dog
compare tea and coffee and tell me which is healthier
what is love and why does it hurt
how to make tea and coffee at home
how to cook rice and dal together
""")

QUESTIONS = rows("""
who is the prime minister of india
who is the president of america
who won the world cup
who won the ipl last year
who won yesterday's match
who is the richest man in the world
who wrote harry potter
who painted the mona lisa
who discovered gravity
who sings kesariya
who is playing today
what is the capital of australia
what is the population of india
what is the tallest building in the world
what is the speed of light
what is the full form of nasa
what is the price of gold today
what is the price of petrol today
what is the price of iphone 16
what is the dollar rate today
what is the time in new york
what is the score
what is the ipl schedule
what is a black hole
what is the height of virat kohli
what is the boiling point of water
what is on netflix this month
what is the square root of pi
what is artificial intelligence
what are the seven wonders of the world
what happened today in history
what does a panda eat
what time does the bank open
what time does the match start
when is diwali
when is diwali this year
when is the next holiday
when is eid
when is the next india match
when did india get independence
when does the new season come out
when was the taj mahal built
where is the statue of liberty
where is the world cup being held
where was shah rukh khan born
where do penguins live
why is the sea salty
why do leaves change colour
why do we yawn
why is gold so expensive
how tall is mount everest
how old is amitabh bachchan
how old is the earth
how deep is the ocean
how many countries are there in the world
how many days until christmas
how many calories are in a banana
how many ounces in a litre
how much does a tesla cost
how much is one dollar in rupees
how much water should i drink
how long does it take to boil an egg
how long is the flight to london
how far is the sun
how fast can a cheetah run
how do i remove a stain from a shirt
how do i reset my router
how do you make a paper plane
how do you say hello in japanese
how to make cold coffee
how to remove background from a photo
how to screenshot on a laptop
how to tie a turban
how to apply for a passport
how to clean white shoes
how to stop hiccups
is tomorrow a holiday
is the bank open today
is mars bigger than earth
is pluto a planet
is it a leap year
are bananas good for you
can cats see in the dark
can you eat raw eggs
does chewing gum stay in your stomach
did india win yesterday
will gold prices fall
should i take vitamin d
which country has the most people
which is the largest ocean
which is the longest river
which planet is the biggest
best phones under 20000
best restaurants in mumbai
best movies of 2025
cheapest flights to goa
latest iphone price
latest cricket score
live cricket score
india vs australia score
ind vs eng score
ipl points table
nifty today
sensex today
bitcoin price
gold rate today
petrol price in delhi
train timings to agra
upcoming movies
new movies in theatres
tomorrow's horoscope
world cup schedule
neet exam date
symptoms of vitamin d deficiency
home remedies for cough
places to visit in rajasthan
capital of mongolia
currency of japan
kal ka match kaun jeeta
bharat ka sabse bada rajya kaun sa hai
diwali kab hai
aaj ka match kab hai
petrol ka rate kya hai
""")

TODO = rows("""
call mom
call the bank
call the plumber
call rahul back
pay the electricity bill
pay the rent
pay the phone bill
pay the credit card bill
buy milk
buy vegetables
buy a gift for priya
buy medicine
buy groceries and milk
get a haircut
get the car serviced
get the laundry
drink water
drink more water
take my medicine
take the medicine
take my vitamins
take out the trash
take the dog for a walk
take the cake out of the oven
check the oven
check the rice
check my email
check the mail
send the report
send the email to hr
send the invoice
submit the assignment
submit the form
finish the presentation
finish my homework
study for the exam
study maths
read ten pages
go to the gym
go to the bank
go for a run
go to the dentist
pick up the kids
pick up the parcel
pick up mom from the station
pick up the dry cleaning
book the tickets
book a table for dinner
book the train tickets
book a doctor's appointment
renew my passport
renew the insurance
recharge my phone
charge the laptop
charge my phone
water the plants
feed the cat
feed the dog
wish neha happy birthday
wish dad
wake up early
turn off the heater
turn off the water pump
switch off the gas
switch off the motor
lock the door
close the windows
bring the documents
bring my laptop to work
pack my bags
pack for the trip
do the laundry
do the dishes
do my homework
clean my room
clean the kitchen
cancel the subscription
cancel netflix
return the library books
return the shoes to amazon
reply to the email
reply to amit
meet rohan
meet the client
attend the meeting
attend the wedding
join the call
join the meeting
start the washing machine
start the dishwasher
stop the water tank
watch the match
watch the new episode
order food
order dinner
order the cake
print the tickets
print the notes
update my resume
apply for the job
apply sunscreen
practice guitar
practise coding
meditate
stretch
sleep early
eat something
eat lunch
have lunch
have breakfast
leave for the airport
leave for work
the meeting
the doctor's appointment
the match
my dentist appointment
the parent teacher meeting
my flight
the exam
mom's birthday
the electricity bill
the gas cylinder
the project deadline
the interview
i have a meeting
i have to call the doctor
i need to buy eggs
i have an exam
there is a match tonight
dad's birthday is coming
doodh lana hai
bill bharna hai
dawai leni hai
paani peena hai
papa ko call karna hai
ghar jana hai
gym jana hai
""")

NOTES = rows("""
buy milk and eggs
buy milk bread and butter
the parking is on level 3
the car is parked near gate 2
the locker is number 45
the wifi network name is guest five
the meeting moved to thursday
the plumber comes on monday
the gate closes at ten
the spare key is with the neighbour
call the plumber tomorrow
call the bank about the loan
passport is in the second drawer
the keys are in the blue bag
my shoe size is nine
my locker is on the second floor
my blood group is o positive
rahul owes me lunch
priya likes chocolate cake
neha is allergic to peanuts
flight is at 6 am terminal 3
train number 12345 coach b4
book club on friday
idea for a video about space
idea for a story about a robot who learns to cook
startup idea an app for finding lost pets
new recipe add two spoons of sugar and one cup of flour
exam syllabus chapters one to five
project ideas for college
movies to watch interstellar and inception
songs for the road trip
things to pack for goa
measure the window before buying curtains
ask amit about the projector
return the book to the library
grandma's recipe needs more salt
today was a good day
i weigh seventy two kilos today
ran five kilometres today
spent two hundred on groceries today
the doctor said to rest for two days
meeting notes we agreed to launch in march
quote of the day be kind
doodh aur ande lane hai
kal bijli ka bill bharna hai
chabi pados wali aunty ke paas hai
""")

EVENTS = rows("""
team meeting
meeting
meeting with amit
meeting with the client
project review
standup
interview
job interview
doctor appointment
dentist appointment
dentist
doctor
haircut
gym
yoga class
dance class
guitar class
tuition
maths tuition
exam
physics exam
final exam
birthday party
neha's birthday
rahul's birthday party
mom's birthday
anniversary dinner
wedding
rohan's wedding
wedding reception
lunch with priya
dinner with family
dinner with the team
coffee with sneha
movie with friends
cricket match
football practice
flight to mumbai
train to delhi
trip to goa
parent teacher meeting
bank visit
car service
house warming
webinar
workshop
college fest
farewell party
call with the vendor
presentation
submission deadline
passport appointment
vaccination
""")

LISTITEMS = rows("""
milk
bread
eggs
milk and eggs
milk bread and butter
tomatoes
onions
potatoes
onions and tomatoes
rice
sugar
salt
tea
coffee
paneer
curd
fruits
bananas
apples and oranges
vegetables
green chillies
ginger and garlic
cooking oil
shampoo
soap
toothpaste
detergent
batteries
light bulbs
biscuits
chips
chocolate
cold drinks
chicken
fish
cheese
pasta
noodles
ketchup
dog food
diapers
paper towels
a notebook
pens and pencils
birthday candles
ice cream
doodh
ande
sabzi
finish the report
call the plumber
clean the garage
pay the bills
""")

TRANSLATE = rows("""
good morning
good night
hello
how are you
thank you
thank you very much
i love you
where is the station
where is the bathroom
how much does this cost
i am hungry
i am lost please help me
what is your name
my name is rahul
nice to meet you
happy birthday
water
friend
butterfly
apple
beautiful
excuse me
i don't understand
see you tomorrow
can you help me
i want to go home
the food is delicious
welcome
sorry
please
good luck
i am from india
where can i find a taxi
i would like some coffee
have a nice day
congratulations
""")

CHAT = rows("""
thank you
thanks
thanks a lot
good job
well done
nice
wow
awesome
great
that was fast
you are the best
i love you
i hate you
you are stupid
you are so slow
hello there
hi jarvis
hey jarvis
jarvis
good morning jarvis
good night jarvis
how are you
how are you doing
what's up
who are you
what is your name
who made you
are you there
are you listening
can you hear me
do you like me
will you marry me
i am bored
i'm feeling sad
i'm so tired
i am happy today
i had a long day
it's a beautiful day
nothing much
never mind that was not for you
i was talking to someone else
wait a second
one second
hold on
hmm
umm
uh
okay
ok
alright
fine
cool
yeah
yes
right
so
well
let me think
i don't know
you know what
leave me alone
shut up
haha
that's funny
oh no
oh my god
are you kidding me
what the hell
i think so
maybe
the weather is so nice today
my friend is coming over
i was thinking about something
this is so annoying
that is not what i meant
i said something else
no not that
bhai sun
yaar kya kar raha hai
arre yaar
accha
theek hai
haan
kya baat hai
bahut badhiya
mast
suno
kuch nahi yaar
aur kya chal raha hai
kaise ho jarvis
kya kar sakte ho yaar
main thak gaya hoon
mood off hai
""")
