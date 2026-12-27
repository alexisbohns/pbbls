import { M3Island } from "@/components/layout/M3Island"

/** Edit pebble opens the sentence of `/record`, so it stands on the same ground (#1516). */
export default function EditPebbleLayout({ children }: { children: React.ReactNode }) {
  return <M3Island>{children}</M3Island>
}
