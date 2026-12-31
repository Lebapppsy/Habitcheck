# Habitcheck

A fast yes/no habit tracker. Tap a habit when you do it: green is yes, red is no.

- **Past days:** use the arrows beside the date to go back and correct a day you missed.
- **Statistics:** yes and no totals (tap the right side to add one, the left side to take one away, the pencil to type; a yes added this way takes one off the no's, and one taken away puts it back), timelines from a week to all time, and the habits that tend to happen on the same days.
- **Export:** one CSV with a row per habit: its totals, then a Yes or No for each day.
- **Backup:** optional. Every change can be saved to a private GitHub repository of yours. Without it, clearing the browser's site data deletes your habits.

## Run it

There is nothing to build or install. Serve the folder and open it:

    python3 -m http.server 8000

To put it online with GitHub Pages: Settings > Pages > Deploy from a branch > `main`, folder `/ (root)`.
On a phone, open the page and choose "Add to Home screen". It then works offline.

There is also an [Android app](android/README.md) with a Home screen widget. It shows this same page, keeps a full copy on the phone and syncs with the same backup.

## How counting works

- A habit is tracked from the day you add it. Each finished day without a yes is a no. Today becomes a no only when the day is over.
- Below the numbers in Statistics, one line per habit says whether it was done yesterday and what that added.
- Editing a total stores the difference and leaves the day-by-day history, and so the graphs, unchanged.
- Links between habits use the phi coefficient (Pearson's correlation for yes/no data) over finished days both habits were tracked, from 7 days on. Only positive ones are shown.

## Backup

Tap "Set up backup" under the date. You need a private repository and a fine-grained token that can write "Contents" in that repository only. The token is kept in the browser and sent only to GitHub. Never commit it here: this repository is public.

- Changes are saved on the device first and sent about two seconds later, as commits to `habits.json`. Offline changes are sent the next time you are online with the app open.
- To use the app on another device or browser, tap the line under the date and choose "Connect another device or browser". You get a link to open there and a code to type. The link carries the token encrypted with that code.
- Connected devices stay in sync. Changes made on two devices are combined, and an empty device never replaces saved habits.
- To go back to an older version, open the history of `habits.json` in that repository.

## Credits

The font is [Outfit](https://github.com/Outfitio/Outfit-Fonts), under the SIL Open Font License (`fonts/LICENSE.txt`).
