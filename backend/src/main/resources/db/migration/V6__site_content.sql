create table site_content (
    key           text primary key check (key ~ '^[a-z0-9-]+$'),
    title         text        not null,
    body_markdown text        not null,
    updated_at    timestamptz not null default now()
);

insert into site_content (key, title, body_markdown) values
('about', 'about dazé', $md$
Dazé was born out of the founder's love for fashion, travel and discovering new places, along with a growing boredom with the repetitive styles offered by everyday fast-fashion brands. With wardrobes often filled with the same basics and designs seen everywhere, came the idea of creating something different — something that felt fresh, playful and had its own identity.

What started as a simple idea slowly turned into a dream of building a brand from scratch, bringing together playful prints, fun colours, thoughtful details and the perfect silhouettes.

At Dazé, we believe getting dressed should feel exciting, effortless and a little more personal. Our pieces are designed to take you from everyday outings to your vacation wardrobe, without compromising on comfort or individuality.

We also believe the little things make all the difference. That's why every Dazé order comes with packaging personalised with the customer's name, making every parcel feel a little more special and truly their own. Because we want every customer to feel just as special as the pieces they receive.

With love,
Disha.
$md$),

('privacy', 'privacy policy', $md$
_Last updated: 27 November 2026_

At Dazé, your privacy matters to us. We value the trust you place in our brand and are committed to protecting your personal information. This Privacy Policy explains how we collect, use and safeguard your information when you visit our website or make a purchase.

## 1. Information We Collect

When you visit our website, place an order or contact us, we may collect the following information:

- Full name
- Email address
- Contact number
- Shipping and billing address
- Order and purchase details
- Payment-related information processed through secure payment gateways
- Information collected through cookies and website analytics

## 2. How We Use Your Information

We use your information to:

- Process and deliver your orders.
- Provide order confirmations and shipping updates.
- Personalise your shopping experience.
- Respond to customer queries and requests.
- Improve our products, website and services.
- Share promotional updates and offers, where you have opted in.

## 3. Personalised Packaging

At Dazé, we believe the little details make every purchase special. We use the customer's name to personalise order packaging. This information is used solely for order-related personalisation and fulfilment.

## 4. Payment Security

All online payments are processed through secure third-party payment gateways. Dazé does not directly store your complete debit or credit card details.

## 5. Sharing of Information

We do not sell or rent your personal information to third parties. However, we may share necessary information with trusted service providers, including:

- Shipping and delivery partners.
- Payment gateway providers.
- Website hosting and technology providers.
- Marketing and analytics services, where applicable.

These parties receive only the information necessary to perform their services.

## 6. Cookies

Our website may use cookies to improve your browsing experience, understand website traffic and remember certain preferences. You can manage or disable cookies through your browser settings.

## 7. Data Protection

We take reasonable measures to protect your personal information against unauthorised access, misuse, alteration or disclosure. However, no online platform can guarantee complete security.

## 8. Your Rights

You may contact us to:

- Request access to your personal information.
- Correct inaccurate personal details.
- Request deletion of your information, subject to applicable legal requirements.
- Opt out of promotional emails or marketing communications.

## 9. Third-Party Links

Our website may contain links to external websites. Dazé is not responsible for the privacy practices or content of these third-party platforms.

## 10. Changes to This Policy

We may update this Privacy Policy from time to time to reflect changes in our business, website or applicable regulations. Any updates will be published on this page.
$md$),

('returns-exchanges', 'return & exchange policy', $md$
At Dazé, every piece is carefully designed and created with love. We want you to love your purchase just as much as we loved creating it!

We encourage you to review our size chart and product details carefully before placing your order.

## 1. Returns

We do not accept returns on any purchases.

## 2. Exchanges

- Exchanges are accepted only for size-related requests, subject to availability.
- Exchange requests must be raised within 48 hours of delivery.
- To request an exchange, email us at [hey.shopdaze@gmail.com](mailto:hey.shopdaze@gmail.com) with your order details.
- The product must be in its original condition — unworn, unwashed, unused and with all original tags attached.
- Products showing signs of wear, damage or alteration will not be eligible for exchange.
- Customers are required to arrange and bear the cost of shipping the product back to us for an exchange.

## 3. Exchange Approval

- All exchange requests are subject to inspection and approval by our team.
- Exchanges cannot be guaranteed if the requested size or style is unavailable.
- An exchange will only be processed once the returned product has been received and approved by our team.
$md$),

('shipping', 'shipping policy', $md$
At Dazé, we want your shopping experience to be as smooth and special as possible. Every order is carefully packed with love and shipped to your doorstep.

## 1. Shipping & Delivery

- Orders are delivered within 7–15 business days.
- Delivery timelines may vary depending on your location and courier services.
- Business days exclude Sundays and public holidays.

## 2. Shipping Options

We offer two shipping options:

- **Standard Shipping:** For regular deliveries.
- **Express Shipping:** For customers who prefer faster delivery.

You can choose your preferred shipping option at checkout.

## 3. Shipping Charges

Shipping charges are calculated based on your selected shipping method and delivery location. You can view the applicable shipping costs directly at checkout before completing your order.

## 4. Order Tracking

Once your order has been dispatched, you will receive the relevant shipping and tracking details to track your package.

## 5. Delays

While we do our best to ensure timely deliveries, unforeseen circumstances, courier delays or external factors may occasionally affect delivery timelines.
$md$),

('terms', 'terms of service', $md$
_Last updated: 27 November 2026_

By accessing or shopping on the Dazé website, you agree to the following terms:

1. **Products:** All products are subject to availability. Colours may vary slightly due to lighting and screen settings.
2. **Pricing & Payments:** All prices are listed in INR. Shipping charges are calculated and displayed at checkout.
3. **Orders:** Customers must provide accurate contact and delivery details. Orders cannot be cancelled once processed or dispatched.
4. **Shipping:** Orders are generally delivered within 7–15 business days. Standard and express shipping options are available.
5. **Returns & Exchanges:** We do not accept returns. Size exchanges are accepted within 48 hours of delivery, subject to availability and our exchange policy.
6. **Intellectual Property:** All brand logos, photographs, designs and website content belong to Dazé and cannot be reproduced without permission.
7. **Privacy:** Customer information is handled according to our Privacy Policy.
8. **Changes:** Dazé reserves the right to update these terms whenever necessary.
$md$);

update site_content set body_markdown = btrim(body_markdown, E'\n');
