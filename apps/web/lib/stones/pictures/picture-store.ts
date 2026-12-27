import { PICTURE_VERSION } from "./picture-key"

/**
 * The pictures kept on this device, in IndexedDB. Two tables: the files, and a
 * light note on each, so that tidying up never reads a picture.
 */
export interface PictureStore {
  read: (key: string) => Promise<Blob | null>
  write: (key: string, picture: Blob) => Promise<void>
}

export interface PictureNote {
  key: string
  version: string
  bytes: number
  /** Milliseconds. */
  usedAt: number
}

const NAME = "pbbls-stone-pictures"
const FILES = "files"
const NOTES = "notes"
/** Set while pictures may exist, so signing out opens no database for someone who has none. */
const MARK = "pbbls.stone-pictures"
const BUDGET = 80 * 1024 * 1024
const DAY = 24 * 60 * 60 * 1000

/**
 * What to throw away: pictures of an older engine, then the longest unseen until
 * a fifth of the budget is free, so that tidying up is rare.
 */
export function picturesToDrop(notes: readonly PictureNote[], version: string, budget: number): string[] {
  const old = notes.filter((note) => note.version !== version)
  const current = notes.filter((note) => note.version === version).sort((a, b) => a.usedAt - b.usedAt)
  const drop = old.map((note) => note.key)
  let bytes = current.reduce((sum, note) => sum + note.bytes, 0)
  if (bytes <= budget) return drop
  for (const note of current) {
    if (bytes <= budget * 0.8) break
    drop.push(note.key)
    bytes -= note.bytes
  }
  return drop
}

const settled = <T>(request: IDBRequest<T>) =>
  new Promise<T>((resolve, reject) => {
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })

const committed = (transaction: IDBTransaction) =>
  new Promise<void>((resolve, reject) => {
    transaction.oncomplete = () => resolve()
    // A failed request ends here too, and only here is the reason known.
    transaction.onabort = () => reject(transaction.error)
  })

let database: Promise<IDBDatabase> | null = null

function open(): Promise<IDBDatabase> {
  database ??= new Promise<IDBDatabase>((resolve, reject) => {
    const request = indexedDB.open(NAME, 1)
    request.onupgradeneeded = () => {
      request.result.createObjectStore(FILES)
      request.result.createObjectStore(NOTES, { keyPath: "key" })
    }
    request.onerror = () => reject(request.error)
    request.onsuccess = () => {
      const opened = request.result
      // Another tab, or the browser, wants it: the next call opens it again.
      opened.onversionchange = () => {
        opened.close()
        database = null
      }
      opened.onclose = () => {
        database = null
      }
      resolve(opened)
    }
  }).catch((error: unknown) => {
    database = null
    throw error
  })
  return database
}

const isFull = (error: unknown) => error instanceof DOMException && error.name === "QuotaExceededError"

/** Safari can lose a connection without a word, and every call on it then fails: once more, on a new one. */
async function inDatabase<T>(run: (db: IDBDatabase) => Promise<T>): Promise<T> {
  const db = await open()
  try {
    return await run(db)
  } catch (error) {
    if (isFull(error)) throw error
    db.close()
    database = null
    return run(await open())
  }
}

/** Bytes kept, once counted. */
let kept: number | null = null
/** Room was made once on a full device. Again and again would empty it for nothing. */
let madeRoom = false

async function tidy(db: IDBDatabase, share = 1): Promise<void> {
  const transaction = db.transaction([FILES, NOTES], "readwrite")
  const done = committed(transaction)
  const notes: PictureNote[] = await settled(transaction.objectStore(NOTES).getAll())
  const total = notes.reduce((sum, note) => sum + note.bytes, 0)
  const drop = new Set(picturesToDrop(notes, PICTURE_VERSION, share < 1 ? total * share : BUDGET))
  for (const key of drop) {
    transaction.objectStore(FILES).delete(key)
    transaction.objectStore(NOTES).delete(key)
  }
  await done
  kept = notes.reduce((sum, note) => sum + (drop.has(note.key) ? 0 : note.bytes), 0)
}

/** Only if it is still there: a note put back after a sign-out would say how someone felt. */
async function noteUse(db: IDBDatabase, key: string): Promise<void> {
  const notes = db.transaction(NOTES, "readwrite").objectStore(NOTES)
  const note: PictureNote | undefined = await settled(notes.get(key))
  if (note) await settled(notes.put({ ...note, usedAt: Date.now() }))
}

async function put(db: IDBDatabase, key: string, picture: Blob): Promise<void> {
  const note: PictureNote = { key, version: PICTURE_VERSION, bytes: picture.size, usedAt: Date.now() }
  const transaction = db.transaction([FILES, NOTES], "readwrite")
  transaction.objectStore(FILES).put(picture, key)
  transaction.objectStore(NOTES).put(note)
  await committed(transaction)
}

export const pictureStore: PictureStore = {
  read: (key) =>
    inDatabase(async (db) => {
      const transaction = db.transaction([FILES, NOTES], "readonly")
      const [picture, note]: [Blob | undefined, PictureNote | undefined] = await Promise.all([
        settled(transaction.objectStore(FILES).get(key)),
        settled(transaction.objectStore(NOTES).get(key)),
      ])
      if (picture && note && Date.now() - note.usedAt > DAY) {
        noteUse(db, key).catch((error) => console.warn("[stones] could not note a picture's use:", error))
      }
      return picture ?? null
    }),

  async write(key, picture) {
    localStorage.setItem(MARK, "1")
    await inDatabase(async (db) => {
      try {
        await put(db, key, picture)
      } catch (error) {
        if (!isFull(error) || madeRoom) throw error
        madeRoom = true
        await tidy(db, 0.5)
        await put(db, key, picture)
      }
      if (kept !== null) kept += picture.size
      if (kept === null || kept > BUDGET) await tidy(db)
    })
    // Again: another tab may have erased everything, and its mark, just before.
    localStorage.setItem(MARK, "1")
  },
}

/** Erases every picture of this device. Cheap when there is none. */
export async function erasePictures(): Promise<void> {
  if (!localStorage.getItem(MARK)) return
  try {
    await inDatabase(async (db) => {
      const transaction = db.transaction([FILES, NOTES], "readwrite")
      transaction.objectStore(FILES).clear()
      transaction.objectStore(NOTES).clear()
      await committed(transaction)
    })
  } catch (error) {
    console.warn("[stones] could not empty the pictures, deleting them all:", error)
    await settled(indexedDB.deleteDatabase(NAME))
  }
  kept = 0
  localStorage.removeItem(MARK)
}
