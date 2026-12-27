import { M3Island } from "@/components/layout/M3Island"

/** Over <main>'s immersive padding, given back inside: the ground reaches every edge from the first paint. */
const TO_THE_EDGES =
  "-mx-4 -mt-[calc(2rem+var(--safe-area-top))] -mb-[calc(2rem+var(--safe-area-bottom))] min-h-[calc(100%+4rem+var(--safe-area-top)+var(--safe-area-bottom))] px-4 pt-[calc(2rem+var(--safe-area-top))] pb-[calc(2rem+var(--safe-area-bottom))]"

/** Recording wears the brand M3 roles, as the tabs and the moment page do (#1516). */
export default function RecordLayout({ children }: { children: React.ReactNode }) {
  return <M3Island className={TO_THE_EDGES}>{children}</M3Island>
}
