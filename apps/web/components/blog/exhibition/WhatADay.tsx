import { Arrivals } from "./Arrivals"
import { Colophon } from "./Colophon"
import { CutUpClose } from "./CutUpClose"
import { EverySize } from "./EverySize"
import { Layers } from "./Layers"
import { LeanTheLight } from "./LeanTheLight"
import { MakeOne } from "./MakeOne"
import { NineKinds } from "./NineKinds"
import { OpeningScatter } from "./OpeningScatter"
import { PageStonesProvider } from "./PageStonesProvider"
import { ReadOne } from "./ReadOne"
import { SaidNo } from "./SaidNo"
import { StoneStageProvider } from "./StoneStageProvider"
import styles from "../blog.module.css"

/** "What a day is made of", in the order it is walked. */
export function WhatADay() {
  return (
    <StoneStageProvider>
      <PageStonesProvider>
        <article className={styles.exArticle}>
          <OpeningScatter />
          <ReadOne />
          <NineKinds />
          <Layers />
          <CutUpClose />
          <LeanTheLight />
          <EverySize />
          <MakeOne />
          <Arrivals />
          <SaidNo />
          <Colophon />
        </article>
      </PageStonesProvider>
    </StoneStageProvider>
  )
}
