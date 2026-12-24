"use client"

import { useState } from "react"
import { CameraFocus } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { ListGroupHeader } from "@/components/m3/ListGroupHeader"
import { M3Switch } from "@/components/m3/M3Switch"
import { SettingsGroup } from "@/components/settings/SettingsGroup"
import { SettingsRow } from "@/components/settings/SettingsRow"
import { useAuth } from "@/lib/data/auth-context"

/**
 * The usual answer to "share the photo too" (#1850), for the next moments
 * shared. Written at once, like the appearance choices, not with the page's Save.
 */
export function SharingSection() {
  const t = useTranslations("settings.sharing")
  const { profile, updateProfile } = useAuth()
  const [writing, setWriting] = useState<boolean | null>(null)

  const handleChange = async (share: boolean) => {
    setWriting(share)
    try {
      await updateProfile({ default_share_photos: share })
    } catch (err) {
      console.error("[settings] sharing preference failed:", err)
      toast.error(t("error"))
    } finally {
      setWriting(null)
    }
  }

  return (
    <section className="flex flex-col gap-2">
      <ListGroupHeader id="settings-sharing">{t("title")}</ListGroupHeader>
      <SettingsGroup aria-labelledby="settings-sharing">
        <SettingsRow
          icon={CameraFocus}
          trailing={
            <M3Switch
              checked={writing ?? profile?.default_share_photos === true}
              disabled={writing !== null || !profile}
              onCheckedChange={(checked) => void handleChange(checked)}
              aria-label={t("photos")}
            />
          }
        >
          {t("photos")}
          <span className="block text-xs font-normal text-muted-foreground">{t("photosHint")}</span>
        </SettingsRow>
      </SettingsGroup>
    </section>
  )
}
