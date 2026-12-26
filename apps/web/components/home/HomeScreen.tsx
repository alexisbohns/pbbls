"use client"

import { AboutPebbles } from "./AboutPebbles"
import { FirstFive } from "./FirstFive"
import { HomeGreeting } from "./HomeGreeting"
import { HomeMonth } from "./HomeMonth"
import { MonthlyWraps } from "./MonthlyWraps"
import { QuickActions } from "./QuickActions"

/**
 * Home (#1384): the month, the greeting and the quick actions, then the first
 * five, the monthly wraps and About Pebbles, in one reading column (spec D22).
 */
export function HomeScreen() {
  return (
    <div className="mx-auto flex max-w-md flex-col gap-11 px-4 pt-[1.375rem]">
      <header className="flex flex-col">
        <div className="mb-[22px]">
          <HomeMonth />
        </div>
        <div className="px-1">
          <HomeGreeting />
        </div>
        <div className="mt-[26px]">
          <QuickActions />
        </div>
      </header>
      <FirstFive />
      <MonthlyWraps />
      <AboutPebbles />
    </div>
  )
}
