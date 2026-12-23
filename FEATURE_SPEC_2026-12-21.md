# Repeateck feature update — 21 Dec 2026

Reference: screenshots of a Sudanese course app (Fanoos-style) shared by Mustafa.
Goal: same feature set, Repeateck's own blue/cyan/amber theme, Arabic RTL first.

## Features to add
1. Home: greeting + search (course/trainer), continue-learning card with progress, category chips, trainers row, recommended courses, bottom nav (home, my courses, downloads, account), WhatsApp support button.
2. Course catalog cards: cover, category + discount badges, title, instructor, lectures count, duration, students count, price in SDG (e.g. 29 ألف ج.س) or free.
3. Course detail: cover, title + English subtitle, students count, ratings placeholder, instructor card with profile button, stats (lectures, hours, certificate), content/overview tabs, locked lecture list with durations, sticky price + subscribe button, share/favourite.
4. Checkout (إتمام الطلب): course summary, optional certificate add-ons (local +29k SDG, international +39k SDG, both selectable, can order later), coupon code field, order summary, total, continue to payment.
5. Payment (طريقة الدفع): bank transfer (SDG, upload receipt, team reviews then activates) vs bank card (USD, instant activation), order summary, continue to transfer details.
6. Data model: course price SDG/USD, discount, studentsCount, rating, certificate options/prices, coupon, order + payment proof status (pending review/approved/rejected) in Firestore; admin approves bank-transfer orders to enroll student.
7. Google Sign-In: code exists (GoogleAuthHelper). Needs Firebase console: enable Google provider, add app SHA-1/SHA-256, download google-services.json into app/. No keystore or google-services.json in repo yet — Mustafa must provide/approve account access and signing key info.

## Rules
- Keep Repeateck theme colors (Color.kt). Arabic strings in values-ar, English in values.
- No real payment gateway yet: card option is UI + placeholder state until Mustafa chooses a provider. Bank transfer is manual review.
- Do not invent bank account details; use clearly marked placeholders for Mustafa to fill.
- Report to Mustafa at 7 PM CAT today with what is done, tested, and anything needing his permission/approval.
