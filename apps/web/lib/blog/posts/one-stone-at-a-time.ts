import type { BlogPost } from "@/lib/blog/types"

/**
 * "One stone at a time" (#1887): how the new stones came into the web app, and
 * what it taught us. The times are those of the delivery plan
 * (`docs/superpowers/plans/2026-12-25-new-stones-in-the-apps.md`); the screens
 * show the design sandbox, never anyone's journal.
 */
export const oneStoneAtATime: BlogPost = {
  slug: "one-stone-at-a-time",
  documentTitle: "One Stone at a Time",
  title: "One stone at a time",
  kicker: "Pebbles · behind the scenes",
  standfirst:
    "The new stones are in the web app. Drawing them was the easy part. Choosing when to draw them, and measuring it honestly, was the work.",
  byline: "From the maker of Pebbles",
  publishedOn: "2026-12-27",
  body: [
    {
      kind: "paragraph",
      text: [
        "Pebbles is a journal of moments. You note a moment, you say how it was and what you felt, and it becomes a small stone. A few days ago we showed ",
        { text: "the new stones", href: "/blog/what-a-day-is-made-of" },
        ": nine matters, from starry opal to labradorite, drawn entirely in code. At the time they only lived on this blog. Since 27 December they are in the web app, on every pebble you have ever made.",
      ],
    },
    {
      kind: "figure",
      n: 1,
      file: "01-path.jpg",
      alt: "The Path on a phone, by day on the left and by night on the right. Beside each moment lies its stone: green opals for gratitude and content, a pink one for pride, a small black one for guilt.",
      width: 1360,
      height: 1140,
      size: "full",
      caption: "The Path with its new stones, by day and by night. The moments are examples, not someone's journal.",
    },
    {
      kind: "paragraph",
      text: "This is the story of the step between the two. On the blog, a page shows stones we picked. In the app, a page shows your stones, as many as you have, on the phone you have, while your thumb is already scrolling. That changed almost everything except the drawing.",
    },

    { kind: "heading", text: "One place that knows what a stone is" },
    {
      kind: "paragraph",
      text: "Before touching the app, we moved the drawing code out of the blog and into a package of its own. It is the only place where a stone is described. The blog and the web app draw from it today, and the iPhone and Android apps will take their stones from the same description. If each had its own version, the same moment would slowly become a different stone on each screen.",
    },
    {
      kind: "paragraph",
      text: "The package answers one question: given this pebble, which stone is it? It looks at how the moment was, how strong it was, the one or two emotions you gave it, and the sign it carries. It takes a number from the pebble's own identity to place the grain, so two pebbles with the same answers still differ. Then the size on screen and the theme decide how finely it is drawn, and in which light. Nothing else counts. The same pebble gives the same stone every time.",
    },
    {
      kind: "figure",
      n: 2,
      file: "02-pebble-to-stone.jpg",
      alt: "Five facts on the left and the stone they make on the right. Good gives a round shape, very strong the largest size, pride then joy a starry opal in pink and gold, family the carved sign, and the pebble's own number its grain.",
      width: 1360,
      height: 1068,
      size: "full",
      caption: "What a pebble says, and what the stone does with it.",
    },
    {
      kind: "paragraph",
      text: "The signs needed care too. On the blog, the engine knew nine drawings by name. In the app, a sign can be a drawing you made with your finger: a dot, a single dash, or a dense scribble. So the package learned to carve any drawing, to simplify the very long ones, and to keep the smallest ones visible.",
    },

    { kind: "heading", text: "Draw it once, keep the picture" },
    {
      kind: "paragraph",
      text: "A stone is heavy to draw and light to show. So the app draws each stone once, saves the result as a picture on your device, and shows that picture from then on. A picture weighs between 6 and 21 kilobytes. They never leave your device, and they are erased when you sign out.",
    },
    {
      kind: "paragraph",
      text: "New stones are drawn one at a time, starting with the one nearest the middle of the screen. The drawing happens in a worker, a second program that runs beside the page, so that the page itself never has to wait. When nothing is left to draw, the worker closes. At rest, nothing runs.",
    },
    {
      kind: "figure",
      n: 3,
      file: "03-journey.jpg",
      alt: "A diagram. A stone comes near the screen and its flat shape holds the place. If its picture is kept on this device, it is shown. If not, the app waits until the page has stopped scrolling, draws one stone away from the page, keeps its picture, and shows it.",
      width: 1360,
      height: 1354,
      size: "mid",
      caption: "The way of a stone to the screen. The second visit takes the short side.",
    },
    {
      kind: "paragraph",
      text: "Meanwhile, something has to be there. The first thing you see is a flat shape: the outline of the stone, in the colour of its main emotion. It has the right size and the right place, so nothing moves when the picture arrives. And if a stone cannot be drawn on some device, the flat shape stays, with its sign on it. Each step can fail, and the one before it is still a good answer.",
    },
    {
      kind: "figure",
      n: 4,
      file: "04-three-steps.jpg",
      alt: "The same stone four times: a flat purple outline, the finished pink and gold opal, then the opal twice more with the light leaning one way and the other, its glints and its shadow moved.",
      width: 1360,
      height: 1440,
      size: "mid",
      caption: "Flat shape, picture, light. If a step is missing, the one before it stays.",
    },

    { kind: "heading", text: "The slow part is not the drawing" },
    {
      kind: "paragraph",
      text: "Then we tried it on real phones, and met the real cost. A phone does not run our drawing code as it is. It first has to translate it for its graphics chip, once for each matter. On a Pixel 8, the first stone of a matter took 1.4 to 4.1 seconds. The stones after it took a few hundredths of a second.",
    },
    {
      kind: "paragraph",
      text: "So making the drawing itself faster would have changed nothing. What helped was giving the phone less to translate: one small shared program for the relief of all nine matters, loops it only has to read once, and a table in place of a long calculation. To find out what was expensive, we replaced one function at a time by almost nothing, and timed the rest. The first stone of a matter came down to between 0.7 and 1.5 seconds. Each further stone became a little slower, a trade we were happy to make.",
    },
    {
      kind: "figure",
      n: 5,
      file: "05-first-stone.jpg",
      alt: "Bars of seconds on a Pixel 8. The first stone of a matter took 1.4 to 4.1 seconds before and 0.7 to 1.5 after. Each further stone takes 0.05 to 0.1.",
      width: 1360,
      height: 830,
      size: "full",
      caption: "Preparing a matter against drawing one more stone, from matter to matter, with nothing kept from earlier visits.",
    },
    {
      kind: "paragraph",
      text: "The worst case we could build, a full screen with all nine matters, never drawn before, went from 23 to 13 seconds on that phone. On an iPhone 15 the gain was smaller, from 15 to 12.6 seconds. That is still long, and it is why the flat shapes matter. But it happens rarely: the same screen, once its pictures are kept, shows on the Pixel in 0.14 seconds.",
    },
    {
      kind: "paragraph",
      text: "We checked that lighter did not mean different. On 66 reference stones, the new pictures are, on average, three thousandths of a level away from the old ones, on a scale of 255.",
    },

    { kind: "heading", text: "The jolt under the thumb" },
    {
      kind: "paragraph",
      text: "One defect did not show in any table. On the Pixel, scrolling sometimes stopped for about 0.3 seconds. That should have been impossible, since the drawing was not done by the page. But Chrome on Android translates the drawing code on the very thread that shows the page, even when a worker asks for it. The page's program was free. Its display was not.",
    },
    {
      kind: "paragraph",
      text: "The answer is a bit of patience. No stone is started until the page has been still for 0.2 seconds. It is not a perfect cure: if you begin to scroll while a matter is already being prepared, a short pause can remain, once per matter. The lesson is about measuring. We had timed the drawing at rest, and we believed that everything was already drawn when we scrolled. A few stones were not. The defect lived where the two met.",
    },

    { kind: "heading", text: "Look at it at its real size" },
    {
      kind: "paragraph",
      text: "The stones had been approved large, at 74 points and more. A list shows them at 56. At that size the engine had been using a simpler drawing, one meant for stones of 34 points, and we had not looked at the two side by side. In a list, by night, dark stones wore a pale rim and the night opal was not recognised at all.",
    },
    {
      kind: "figure",
      n: 6,
      file: "06-list-size.jpg",
      alt: "A starry opal, a night opal and a labradorite on a night ground, in two rows. In the simple drawing the carving is thick and flat and the surface smooth. In the full drawing the lines are finer and the stone has its grain.",
      width: 1360,
      height: 1098,
      size: "full",
      caption: "The simple drawing and the full one, both made for a list and enlarged here. Redrawn for this post with today's engine, so the faults we have fixed since are not in it.",
    },
    {
      kind: "paragraph",
      text: "Lists now get the full drawing, and on the Pixel the difference in time is lost in the noise. We also repaired what the close look revealed: a glow that was too wide, gold that looked raised instead of set in. And an old fault of the night opal, a reflection that had leaked over its whole face as grey smears since its very first version. A design is approved at a size and on a background. Somewhere else, it has to be looked at again.",
    },

    { kind: "heading", text: "One stone, alone, in the light" },
    {
      kind: "paragraph",
      text: "When you open a pebble, its stone is alone on the page, and there it can do more. Its light follows your pointer: from anywhere on the page with a mouse, from the stone itself with a finger, so that scrolling never starts it. In a list, the stones stay pictures.",
    },
    {
      kind: "paragraph",
      text: "The picture comes first here too. The live version is only prepared when you first lean the light, and it takes the picture's place without a jump. It draws only while the light moves, and closes after 20 seconds of stillness. If you have asked your device to reduce motion, the stone keeps its picture.",
    },
    {
      kind: "figure",
      n: 7,
      file: "07-two-phones.jpg",
      alt: "The same opened pebble, titled Coffee before anyone woke up, in Chrome on a Pixel 8 and in Safari on an iPhone 15. Both show the same green opal with a gold spiral.",
      width: 1360,
      height: 972,
      size: "full",
      caption: "An example pebble, opened on two real phones, on the live site. One description, the same stone.",
    },

    { kind: "heading", text: "When the test is what's broken" },
    {
      kind: "paragraph",
      text: "On the last day, every alarm we had turned out to be false. A page that nobody can see draws nothing, on purpose. Twice, that looked exactly like a breakdown: once in our own test browser, once in Safari, whose window was hidden. A script scrolled the wrong part of the page and found that nothing moved. Another reported stones that never arrived, and they were outside the visible part of their table, where they had no reason to be drawn.",
    },
    {
      kind: "paragraph",
      text: "The development version misled us as well. It showed the Path's stones after 15 seconds. The version people actually use showed seven of them in 1.3. We now time only that one. And when a check fails, we ask two questions instead of one: what is wrong with the app, and what is wrong with the check?",
    },
    {
      kind: "paragraph",
      text: "The opposite happens too: a fault that only the finished version has. Once installed, a web app keeps its own files to work offline, and answers for them. One of those answers dropped the settings our worker needs to start. The development version does not work that way, and showed nothing of it.",
    },

    { kind: "heading", text: "On real devices" },
    {
      kind: "paragraph",
      text: "Once the stones were live, we opened the site on two phones and in two browsers on a Mac, with example pebbles.",
    },
    {
      kind: "figure",
      n: 8,
      file: "08-browsers.jpg",
      alt: "Seconds until the opened stone shows: 0.65 in Safari on an iPhone 15, 0.4 to 1 in Safari on a Mac, 0.9 in Chrome on a Pixel 8, 1.6 to 2.2 in Firefox on a Mac.",
      width: 1360,
      height: 1016,
      size: "full",
      caption: "An opened pebble on the live site. An order of magnitude, not a contest.",
    },
    {
      kind: "paragraph",
      text: "The light worked in all four. Scrolling was measured on the two phones only: 660 frames on the Pixel and 361 on the iPhone, without a jolt. The slowest case is Firefox on its very first visit, with a new profile: about 7 seconds.",
    },
    {
      kind: "paragraph",
      text: "We did this after the release. It went well, but it was the wrong order, and next time the phones come first. Two things are still to be checked: how the light feels under a real finger, since the touches in our tests were simulated, and the reduced motion setting, which we have not yet looked at on a screen. Nor have we tried a low-end phone.",
    },

    { kind: "heading", text: "Taking the old stones away" },
    {
      kind: "paragraph",
      text: "The old stones went last, in a change of their own that did nothing else. By then no screen used them, so about 2,500 lines of code left without anything moving on screen. Mixed with the arrival of the new ones, the same removal would have been hard to read, and hard to trust.",
    },
    {
      kind: "paragraph",
      text: "It still held a surprise. Among the tests that belonged to the old stones, one was guarding something else: that a sign drawn by a person is always shown safely. Deleted with its neighbours, it would have left without a sound, and every other test would have stayed green. It now watches the places that still show those drawings. When code goes, its tests deserve one question each: what else were you protecting?",
    },
    {
      kind: "paragraph",
      text: "And just before we merged, another change landed in the app. The tools reported no conflict. That only means that no two people had edited the same lines, not that the whole still works. So we ran every check again on the two together, and only then released.",
    },

    { kind: "heading", text: "What we keep" },
    {
      kind: "paragraph",
      text: "If one idea holds all this together, it is that the picture was never the problem. The time before it was. Prepare little, draw once, never draw under a moving thumb, and always have something simpler to show.",
    },
    {
      kind: "paragraph",
      text: "The rest is about looking. Look at the size people will see. Time the version people will use. Hold the phone they will hold. And doubt the measure as readily as the thing measured.",
    },
    {
      kind: "paragraph",
      text: "The iPhone and Android apps still show the old stones, so for now the same pebble looks different there. They come next, in the same order: the kept pictures, the screens, the light, then the goodbye to the old ones. This time, we start on the phone.",
    },
  ],
}
