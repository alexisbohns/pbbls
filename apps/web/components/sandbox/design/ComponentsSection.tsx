"use client"

import { Flame, Leaf, UserRound } from "lucide-react"
import { KarmaDot, PebbleRound, People, Slider, Sparkles, Stack, Trash } from "@pbbls/icons"
import { PBBLS_ICON_SIZE, type PbblsIconComponent } from "@/lib/icons/pbbls-icon"
import { cn } from "@/lib/utils"
import { Button } from "@/components/ui/button"
import { PeopleRowSpecimen } from "./PeopleRowSpecimen"
import { PageHeader } from "@/components/layout/PageHeader"
import { EmptyState } from "@/components/layout/EmptyState"
import { PebbleCard } from "@/components/path/PebbleCard"
import { PathEmptyState } from "@/components/path/PathEmptyState"
import { GamificationBlock } from "@/components/path/GamificationBlock"
import { PebbleVisual } from "@/components/pebble/PebbleVisual"
import { IntensityDots, PositivenessIndicator } from "@/components/pebble/PebbleIndicators"
import { SoulCard } from "@/components/souls/SoulCard"
import { SoulsEmptyState } from "@/components/souls/SoulsEmptyState"
import { CollectionCard } from "@/components/collections/CollectionCard"
import { ModeBadge } from "@/components/collections/ModeBadge"
import { ProfileBanner } from "@/components/profile/ProfileBanner"
import { StatsCard } from "@/components/profile/StatsCard"
import { DataTile } from "@/components/profile/DataTile"
import { ShortcutTile } from "@/components/profile/ShortcutTile"
import { SectionCard } from "@/components/profile/SectionCard"
import { LabCard } from "@/components/profile/LabCard"
import { SettingsGroup } from "@/components/settings/SettingsGroup"
import { SettingsRow } from "@/components/settings/SettingsRow"
import { EMOTIONS } from "@/lib/config/emotions"
import { useCollections } from "@/lib/data/useCollections"
import { isCompleted, stoneLookOf } from "@/lib/data/moment-row"
import { soulMomentCounts } from "@/lib/data/moment-lists"
import { useMoments } from "@/lib/data/useMoments"
import { DESIGN_ASSIDUITY, DESIGN_PROFILE, DESIGN_RIPPLE } from "@/lib/seed/design-fixtures"
import { SANDBOX_MARK_MAP, SANDBOX_SOULS } from "@/lib/seed/sandbox-pebbles"
import { DesignSection } from "./DesignSection"
import { Specimen } from "./Specimen"
import { AchievementSpecimens } from "./AchievementSpecimens"
import { SpineWeekSpecimen } from "./SpineWeekSpecimen"
import { OpenedStoneSpecimen } from "./OpenedStoneSpecimen"
import { StonePictureSpecimen } from "./StonePictureSpecimen"
import { StoneSpecimens } from "./StoneSpecimens"

/** The four drawings the sizes specimen shows at every size (spec D7). */
const SIZE_SAMPLES: readonly { key: string; Icon: PbblsIconComponent }[] = [
  { key: "pebble-round", Icon: PebbleRound },
  { key: "people", Icon: People },
  { key: "karma-dot", Icon: KarmaDot },
  { key: "trash", Icon: Trash },
]
const SIZE_TEXT = ["text-xs", "text-sm", "text-base"] as const

function markOf(id: string | undefined | null) {
  return id ? SANDBOX_MARK_MAP.get(id) : undefined
}

function soulNames(ids: string[]): string[] {
  return SANDBOX_SOULS.filter((s) => ids.includes(s.id)).map((s) => s.name)
}

export function ComponentsSection() {
  const { moments } = useMoments()
  const completed = moments.filter(isCompleted)
  const soulCounts = soulMomentCounts(moments)
  const { collections } = useCollections()

  return (
    <DesignSection
      id="components"
      title="Components"
      description="The most-used feature components, fed by the fixture store. Links are inert on this page."
    >
      <Specimen id="pebble-card">
        {completed.slice(0, 2).map((moment) => (
          <div key={moment.id} className="w-80">
            <PebbleCard
              moment={moment}
              emotion={EMOTIONS.find((e) => e.id === moment.pebble.emotion_id)}
              soulNames={soulNames(moment.pebble.soul_ids)}
            />
          </div>
        ))}
      </Specimen>

      <Specimen id="path-empty-state">
        <div className="w-full max-w-md">
          <PathEmptyState />
        </div>
      </Specimen>

      <Specimen id="gamification-block">
        <GamificationBlock
          icon={Flame}
          label="Bounce"
          value={3}
          dialogTitle="Bounce"
          dialogDescription="Days in a row with at least one pebble."
        />
        <GamificationBlock
          icon={Stack}
          label="Karma"
          value={42}
          dialogTitle="Karma"
          dialogDescription="Earned by recording and caring for pebbles."
        />
      </Specimen>

      <Specimen id="pebble-visual">
        {completed.slice(0, 4).map((moment) => (
          <div key={moment.id} className="size-24">
            <PebbleVisual look={stoneLookOf(moment)} />
          </div>
        ))}
      </Specimen>

      <StonePictureSpecimen />
      <OpenedStoneSpecimen />
      <StoneSpecimens />

      <SpineWeekSpecimen />
      <AchievementSpecimens />

      <Specimen id="pebble-indicators">
        {([1, 2, 3] as const).map((intensity) => (
          <IntensityDots key={intensity} intensity={intensity} />
        ))}
        {[-1, 0, 1].map((value) => (
          <PositivenessIndicator key={value} value={value} />
        ))}
      </Specimen>

      <PeopleRowSpecimen />

      <Specimen id="soul-card">
        {SANDBOX_SOULS.slice(0, 3).map((soul) => (
          <div key={soul.id} className="w-60">
            <SoulCard
              soul={soul}
              mark={markOf(soul.glyph_id)}
              momentCount={soulCounts.get(soul.id) ?? 0}
            />
          </div>
        ))}
      </Specimen>

      <Specimen id="souls-empty-state">
        <div className="w-full max-w-md">
          <SoulsEmptyState />
        </div>
      </Specimen>

      <Specimen id="collection-card">
        {collections.map((collection) => (
          <div key={collection.id} className="w-72">
            <CollectionCard collection={collection} />
          </div>
        ))}
      </Specimen>

      <Specimen id="mode-badge">
        <ModeBadge mode="stack" />
        <ModeBadge mode="pack" />
        <ModeBadge mode="track" />
      </Specimen>

      <Specimen id="profile-banner">
        <div className="w-full max-w-md">
          <ProfileBanner
            displayName={DESIGN_PROFILE.display_name}
            memberSince="Nov 2, 2025"
            glyph={markOf(DESIGN_PROFILE.glyph_id) ?? null}
          />
        </div>
      </Specimen>

      <Specimen id="stats-card">
        <div className="w-full max-w-md">
          <StatsCard
            ripple={DESIGN_RIPPLE}
            assiduity={DESIGN_ASSIDUITY}
            daysPracticed={19}
            pebbles={completed.length}
            karma={42}
          />
        </div>
      </Specimen>

      <Specimen id="data-tile">
        <DataTile value={128} icon={Sparkles} label="Pebbles" />
        <DataTile value={null} icon={Leaf} label="Loading" />
      </Specimen>

      <Specimen id="shortcut-tile">
        <ShortcutTile href="/souls" icon={UserRound} label="Souls" />
        <ShortcutTile href="/settings" icon={Slider} label="Settings" />
      </Specimen>

      <Specimen id="section-card">
        <SectionCard className="w-80">
          <p className="text-sm">Content in a section card.</p>
        </SectionCard>
      </Specimen>

      <Specimen id="lab-card">
        <div className="w-full max-w-md">
          <LabCard />
        </div>
      </Specimen>

      <Specimen id="settings-row">
        <div className="w-full max-w-md">
          <SettingsGroup aria-label="Example settings group">
            <SettingsRow icon={UserRound} href="/settings">
              Linked row
            </SettingsRow>
            <SettingsRow icon={Leaf} trailing={<span className="text-sm text-muted-foreground">On</span>}>
              Row with a trailing value
            </SettingsRow>
            <SettingsRow onClick={() => {}}>Plain row</SettingsRow>
          </SettingsGroup>
        </div>
      </Specimen>

      <Specimen id="page-header">
        <div className="w-full max-w-md">
          <PageHeader title="Page title" backHref="/profile" rightSlot={<Button size="sm">Save</Button>} />
        </div>
      </Specimen>

      <Specimen id="empty-state">
        <div className="w-full max-w-md">
          <EmptyState
            title="Nothing here yet"
            description="Empty states say what will appear here and offer the next step."
            action={<Button>Do the thing</Button>}
          />
        </div>
      </Specimen>

      <Specimen
        id="pbbls-icon-sizes"
        note="Four drawings at the five PBBLS_ICON_SIZE classes beside 12, 14 and 16 px text. The classes are rem: every size follows the browser's font size, none follows the line, so inline is 16 beside text-xs and text-base alike."
        className="flex-col"
      >
        {SIZE_TEXT.map((text) => (
          <div key={text} className={cn("flex flex-col gap-2", text)}>
            {Object.entries(PBBLS_ICON_SIZE).map(([size, sizeClass]) => (
              <div key={size} className="flex items-center gap-3">
                {SIZE_SAMPLES.map(({ key, Icon }) => (
                  <Icon key={key} className={sizeClass} />
                ))}
                <span>
                  {size} · {text}
                </span>
              </div>
            ))}
          </div>
        ))}
      </Specimen>
    </DesignSection>
  )
}
