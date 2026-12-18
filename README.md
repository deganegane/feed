# Feed

Osobni feed vijesti za Smart Launcher: aplikacija preko cijelog ekrana koja se otvara gestom, plus widget.

Teme (Hrvatska, AI, Mobiteli, Tech) se izmjenjuju u feedu i mogu se filtrirati. Izvori se uključuju i dodaju u postavkama; ugrađeni popis je u `app/src/main/java/hr/deganegane/feed/data/Model.kt`.

## Instalacija

1. Na GitHubu napravi novi **privatni** repozitorij, npr. `deganegane/feed`.
2. Uploadaj sve datoteke iz ovog paketa (zajedno s mapom `.github`) u granu `main`.
3. GitHub Actions sam izgradi APK (Actions → Build APK). Gotov APK je u **Releases**.
4. Skini APK na Pixel i instaliraj ga.

Svaki novi push na `main` izgradi novu verziju koja se instalira preko stare (potpisuje se istim ključem `app/feed.jks`).

## Preko cijelog ekrana (gesta)

1. Smart Launcher → Upravitelj stranica: ukloni stranicu s lijeve strane.
2. Smart Launcher → Geste → povlačenje udesno → pokreni aplikaciju → **Feed**.

Feed klizne slijeva preko cijelog ekrana, a zatvara se povlačenjem ulijevo ili gestom za natrag.

## Postavljanje widgeta

1. Smart Launcher → postavke → isključi Google feed / panel s vijestima.
2. Dodaj novu početnu stranicu skroz lijevo.
3. Dugo pritisni prazno mjesto → Widgeti → **Feed**.
4. Razvuci widget preko cijele stranice.

↻ osvježava vijesti, ⚙ otvara aplikaciju (izvori, teme, interval osvježavanja).
