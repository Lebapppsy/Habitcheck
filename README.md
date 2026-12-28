# Habitcheck

A fast yes/no habit tracker. Tap a habit when you do it: green is yes, red is no.

- **Statistics:** yes and no totals you can edit, timelines from a week to all time, and the habits that tend to happen on the same days.
- **Export:** one CSV with a row per habit: its totals, then a Yes or No for each day.
- **Private:** everything is stored in your browser on your device. Clearing the browser's site data deletes it, so export now and then.

## Run it

There is nothing to build or install. Serve the folder and open it:

    python3 -m http.server 8000

To put it online with GitHub Pages: Settings > Pages > Deploy from a branch > `main`, folder `/ (root)`.
On a phone, open the page and choose "Add to Home screen". It then works offline.

## How counting works

- A habit is tracked from the day you add it. Each finished day without a yes is a no. Today becomes a no only when the day is over.
- Editing a total stores the difference and leaves the day-by-day history, and so the graphs, unchanged.
- Links between habits use the phi coefficient (Pearson's correlation for yes/no data) over finished days both habits were tracked, from 7 days on. Only positive ones are shown.
