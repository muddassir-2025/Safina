import { useState } from 'react'

/** Put the Play Store address here once the app is live; the buttons follow. */
const PLAY_URL = ''

function Phone({ shot, alt, className = '', eager = false }: { shot: string; alt: string; className?: string; eager?: boolean }) {
  return (
    <div className={`overflow-hidden rounded-[2.2rem] border-[6px] border-ink bg-ink shadow-2xl shadow-black/20 ${className}`}>
      <img
        src={`/shots/${shot}.webp`}
        alt={alt}
        width={640}
        height={1323}
        loading={eager ? 'eager' : 'lazy'}
        className="block h-auto w-full rounded-[1.8rem]"
      />
    </div>
  )
}

function PlayButton() {
  const look = 'inline-flex h-13 items-center rounded-full px-7 font-medium'
  return PLAY_URL ? (
    <a href={PLAY_URL} className={`${look} bg-ink text-sand transition hover:bg-black`}>Get it on Google Play</a>
  ) : (
    <span className={`${look} bg-ink text-sand`}>Coming soon to Google Play</span>
  )
}

function Nav() {
  return (
    <header className="sticky top-3 z-10 px-4">
      <nav aria-label="Main" className="glass mx-auto flex h-14 max-w-3xl items-center justify-between rounded-full pr-6 pl-3">
        <a href="#top" className="flex items-center gap-2.5 font-semibold">
          <img src="/icon.png" alt="" width={34} height={34} className="rounded-[10px]" />
          Safina
        </a>
        <div className="flex gap-4 text-sm text-quiet sm:gap-7">
          <a href="#read" className="py-2 hover:text-ink">Read</a>
          <a href="#dhikr" className="py-2 hover:text-ink">Dhikr</a>
          <a href="#media" className="py-2 hover:text-ink">Media</a>
          <a href="/privacy" className="py-2 hover:text-ink">Privacy</a>
        </div>
      </nav>
    </header>
  )
}

function Hero() {
  return (
    <section id="top" className="mx-auto grid max-w-6xl items-center gap-14 px-6 pt-16 pb-24 md:grid-cols-[1.1fr_1fr] md:pt-24">
      <div>
        <h1 className="font-serif text-5xl leading-[1.08] tracking-tight text-balance sm:text-6xl lg:text-7xl">
          A quiet place for Quran, Hadith and dhikr.
        </h1>
        <p className="mt-6 max-w-md text-lg leading-relaxed text-quiet">
          Safina keeps what you read, count and write in one calm Android app.
        </p>
        <div className="mt-9"><PlayButton /></div>
      </div>
      <div className="relative mx-auto flex w-full max-w-md justify-center items-start">
        <Phone shot="home" alt="Safina's Home with a Quran verse, a hadith and a page to go on reading" eager className="z-1 w-[56%] -rotate-3" />
        <Phone shot="garden" alt="Counting dhikr in the Garden scene, with fruit trees and a rainbow" eager className="mt-14 -ml-8 w-[56%] rotate-4" />
      </div>
    </section>
  )
}

function Reading() {
  return (
    <section id="read" className="mx-auto max-w-6xl px-6 py-20">
      <div className="grid items-center gap-14 md:grid-cols-2">
        <div className="order-2 mx-auto flex max-w-md gap-5 items-start md:order-1">
          <Phone shot="quran" alt="The list of surahs with the place you reached in each" className="w-1/2" />
          <Phone shot="hadith" alt="The Hadith collection with a card to continue reading" className="mt-12 w-1/2" />
        </div>
        <div className="order-1 md:order-2">
          <h2 className="font-serif text-4xl tracking-tight text-balance sm:text-5xl">Pick up at the verse you left.</h2>
          <p className="mt-5 max-w-md text-lg leading-relaxed text-quiet">
            Every surah and every hadith book remembers your place.
          </p>
          <dl className="mt-9 space-y-6">
            {[
              ['The whole Quran', 'Arabic with an English translation, recitation, search and bookmarks.'],
              ['Hadith that work offline', 'Read a full book, or one hadith at a time.'],
              ['Nothing but Facts', 'Longer pages to learn from, with adjustable text size.'],
            ].map(([name, text]) => (
              <div key={name}>
                <dt className="font-semibold">{name}</dt>
                <dd className="mt-1 text-quiet">{text}</dd>
              </div>
            ))}
          </dl>
        </div>
      </div>
    </section>
  )
}

const SCENES = [
  { shot: 'start', name: 'Garden, at the start', text: 'Bare trees and dry ground.' },
  { shot: 'garden', name: 'Garden, when you finish', text: 'Fruit, flowers, animals and a rainbow.' },
  { shot: 'ocean', name: 'Ocean', text: 'Fish and jellyfish under moving sunlight.' },
  { shot: 'winter', name: 'Winter', text: 'Snow, pines and a lit cabin.' },
  { shot: 'twilight', name: 'Twilight', text: 'Hills under a soft evening sky.' },
]

function Dhikr() {
  const [at, setAt] = useState(1)
  const scene = SCENES[at]
  return (
    <section id="dhikr" className="mx-auto max-w-6xl px-6 py-20">
      <div className="glass grid items-center gap-12 rounded-[2.5rem] p-8 sm:p-14 md:grid-cols-2">
        <div>
          <h2 className="font-serif text-4xl tracking-tight text-balance sm:text-5xl">Scenes that grow as you count.</h2>
          <p className="mt-5 max-w-md text-lg leading-relaxed text-quiet">
            Tap to count. The scene changes with you until you reach your target.
          </p>
          <div role="group" aria-label="Choose a scene" className="mt-8 flex flex-col items-start gap-1">
            {SCENES.map((s, i) => (
              <button
                key={s.shot}
                type="button"
                aria-pressed={i === at}
                onClick={() => setAt(i)}
                className={`-ml-4 cursor-pointer rounded-2xl px-4 py-2.5 text-left transition ${i === at ? 'bg-leaf/12' : 'hover:bg-black/4'}`}
              >
                <span className="block font-semibold">{s.name}</span>
                <span className="block text-sm text-quiet">{s.text}</span>
              </button>
            ))}
          </div>
        </div>
        <Phone key={scene.shot} shot={scene.shot} alt={`Safina's dhikr counter: ${scene.name}`} className="mx-auto w-full max-w-64" />
      </div>
    </section>
  )
}

function Media() {
  return (
    <section id="media" className="mx-auto max-w-6xl px-6 py-20">
      <div className="grid items-center gap-14 md:grid-cols-2">
        <div>
          <h2 className="font-serif text-4xl tracking-tight text-balance sm:text-5xl">Watch YouTube with your guard up.</h2>
          <p className="mt-5 max-w-md text-lg leading-relaxed text-quiet">
            Safina checks titles and thumbnails before you see them, and leaves out the ones that don't belong.
          </p>
          <dl className="mt-9 space-y-6">
            {[
              ['Checked on your phone', 'Thumbnails stay blurred until they pass. They are never sent to us.'],
              ['Searches too', 'When most results are unsuitable, you see none of them.'],
              ['You decide what appears', 'Switch Shorts, posts, the home feed or search on and off.'],
              ['Report what slips through', 'No filter catches everything. A reported video disappears for you at once.'],
            ].map(([name, text]) => (
              <div key={name}>
                <dt className="font-semibold">{name}</dt>
                <dd className="mt-1 max-w-md text-quiet">{text}</dd>
              </div>
            ))}
          </dl>
        </div>
        <Phone shot="media" alt="Media's protection settings, with switches for search, home feed, Shorts, posts and library" className="mx-auto w-full max-w-72" />
      </div>
    </section>
  )
}

function More() {
  return (
    <section className="mx-auto max-w-6xl px-6 py-20">
      <h2 className="max-w-xl font-serif text-4xl tracking-tight text-balance sm:text-5xl">And the rest of your day.</h2>
      <div className="mt-12 grid gap-x-12 gap-y-10 md:grid-cols-3">
        {[
          ['Daily Diary', 'Write with formatting and photos. Entries stay in the app on your phone and are never uploaded.'],
          ['Public Repository', 'Publish something useful under a channel name, and read what others have written.'],
          ['Your own Home', 'Choose which cards you see first, in light or dark.'],
        ].map(([name, text]) => (
          <div key={name} className="border-t border-black/10 pt-5">
            <h3 className="text-lg font-semibold">{name}</h3>
            <p className="mt-2 max-w-md leading-relaxed text-quiet">{text}</p>
          </div>
        ))}
      </div>
    </section>
  )
}

export default function App() {
  return (
    <>
      <Nav />
      <main>
        <Hero />
        <Reading />
        <Dhikr />
        <Media />
        <More />
        <section className="mx-auto max-w-3xl px-6 py-24 text-center">
          <blockquote className="font-serif text-3xl leading-snug text-balance sm:text-4xl">
            “Surely in the remembrance of Allah do hearts find comfort.”
          </blockquote>
          <p className="mt-4 text-quiet">Quran 13:28</p>
          <div className="mt-10"><PlayButton /></div>
        </section>
      </main>
      <footer className="mx-auto flex max-w-6xl flex-wrap justify-between gap-4 border-t border-black/10 px-6 py-8 text-sm text-quiet">
        <p>© {new Date().getFullYear()} Safina</p>
        <div className="flex gap-6">
          <a href="/privacy" className="hover:text-ink">Privacy policy</a>
          <a href="/privacy#delete" className="hover:text-ink">Delete your data</a>
        </div>
      </footer>
    </>
  )
}
