# How suggestions work

The store suggests pieces in four places:

- **Complete the look** on a product page.
- **You may also like** on a product page.
- **Recently viewed** on product pages.
- **Picked for you** on the home page.

Everything runs inside the API. No outside service sees what shoppers browse.

## What's collected, and only with consent

The cookie banner offers **essential only** or **accept all**. Nothing below happens until the shopper picks
**accept all**.

- **Product views and bag adds.** Repeats of the same thing within 30 minutes count once.
- **An anonymous browser id.** It's a cookie called `daze_aid`, HttpOnly, and it lasts a year. It ties a
  signed-out shopper's views together.
- **Paid orders.** These are read straight from the orders table, not collected again.

**Essential only:**
- No events are sent.
- No `daze_aid` cookie is set.
- Recently viewed is kept in that tab only, in session storage, and isn't sent anywhere.

A shopper can change their mind at any time with **cookie choices** in the footer. Switching to essential
only deletes that browser's events and its `daze_aid` cookie. When the shopper is signed in, it also deletes
their account's events from every device.

One address can store at most 500 events a day. Past that, events are dropped, so a script can't fill the
database.

**How long events are kept:**
- Events are deleted after **180 days**, at the start of each nightly run.
- Deleting an account deletes its events.

## The three signals

1. **Content.** Pieces that look alike:
   - category, colours, print, silhouette, price band
   - the words in the name and description

   This works from day one with no shoppers at all, and it always counts. It's rebuilt a few seconds after a
   product is published or changed.
2. **Customers also bought.** Pieces that turn up together in paid orders, and in signed-in shoppers' bags,
   over the last year. Bags of shoppers who aren't signed in don't count: anyone can invent a new browser, so
   they could fake pairs. A pair
   needs at least 2 baskets in common before it counts.
3. **Learned.** A model trained on every shopper's views (worth 1), bag adds (3) and purchases (5). It finds
   tastes that content can't see.

**You may also like** blends the three. Each signal is trusted only as far as the data behind it:

| Signal | Weight |
|---|---|
| Customers also bought | baskets ÷ 500, at most 0.4 (full weight at 500 baskets) |
| Learned | shoppers it was tested on ÷ 1,000, at most 0.4, and only once a model has been published |
| Content | whatever is left, so at least 0.2 |

On a new store, suggestions are pure content and shift toward the other two as orders come in.

**Complete the look** pairs tops with bottoms whose colours go together. Any pairing set by hand on the
product's **complete the look** panel in the console comes first, up to 4.

**Picked for you** starts from what the shopper looked at recently. When signed in **and** they accepted
cookies, it also uses what they've bagged in the last 30 days and what they've bought. It ranks by content
blended with the learned model, using the same weights as above, so new drops show up even before the model
knows them. It leaves out pieces they've already seen. With nothing to go on, it
shows **bestsellers** instead.

Out-of-stock pieces always sort last.

## The nightly run

The run happens every night at **03:15 India time**. In order, it:

1. Deletes events older than 180 days.
2. Stops (**skipped — nothing new**) if nothing has changed since the last good run.
3. Rebuilds content similarity and customers also bought, and publishes both.
4. Trains the learned model and tests it fairly. For each shopper with 3 or more pieces, it hides the piece
   they touched last, trains on the rest, and checks whether that piece shows up in the model's top 4. It
   runs the same test on the content signal alone.
5. Publishes the learned model only if both of these hold:
   - at least **200 shoppers** had 3 or more pieces to test on, **and**
   - the learned model found the hidden piece more often than content did.

   Otherwise the run is marked **kept the current suggestions**: the previous learned model, if any, stays as it is, and the note says
   why.

A failed run changes nothing that shoppers see.

## The suggestions page in the console

**suggestions** in the console menu shows the latest run and its history.

**The latest run** shows four numbers:
- **shoppers with 3+ pieces**: how many shoppers the learned model could be tested on, out of the 200 it
  needs.
- **learned: right in top 4**: the share of tested shoppers whose hidden piece was in the learned model's top
  4 (recall@4). Higher is better.
- **product details: right in top 4**: the same test for the content signal alone. Learned has to beat it
  before it goes live.
- **baskets counted**: the orders and bag-adding days that fed customers also bought.

The small **precision** under each percentage is the same hits divided by 4. It's the number the publish rule
compares.

**Recent runs** lists each run's time, its outcome and both scores. The outcomes are:
- **using what shoppers did**: the new learned model is live.
- **kept the current suggestions**: it wasn't good enough, or there weren't enough shoppers yet. The note
  says which.
- **skipped — nothing new**: nothing had changed since the last run.
- **failed — kept the current suggestions**: the run errored and shoppers see no change.

**run now** starts a run straight away. It always retrains, even when nothing has changed. It asks for your
authenticator code if you haven't entered it recently, and the request is written to the audit log. Only one
run happens at a time; pressing it during a run does nothing. The page updates when the run finishes.

**Expect kept runs for a while.** Until 200 shoppers have each touched 3 or more pieces, every run keeps the current suggestions, and suggestions come from content and customers also bought. That's the design: the store
shouldn't trust a model it can't test.

## Conversion funnel

The **overview** screen has a **shopper funnel** for the last 30 days:
- **viewed a piece**: distinct shoppers who viewed a product
- **added to bag**: distinct shoppers who added to the bag
- **paid for an order**: distinct shoppers who paid

Views and bag adds count only shoppers who accepted cookies, so they undercount. Orders count every buyer, so
the card shows no paid-to-bag percentage, which could pass 100%. Read it for trends, not totals.
