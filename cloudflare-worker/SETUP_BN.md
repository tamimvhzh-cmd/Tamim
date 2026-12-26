# Tamim Downloader — কার্ড ছাড়াই Cloudflare সেটআপ গাইড

**কোনো ক্রেডিট বা ডেবিট কার্ড লাগবে না!** Cloudflare **R2** বাদ দিয়ে শুধু ফ্রি **Workers** (এবং চাইলে ফ্রি **KV**) দিয়েই আপনার নিজের নামে (`https://tamim-downloader.yourname.workers.dev/d/...`) ও ডার্ক-সায়ান ডিজাইনে ডাউনলোড পেজ চালু হবে।

## ধাপ ১: Worker তৈরি ও কোড পেস্ট (কার্ড লাগবে না)
1. ফোনের ব্রাউজারে [dash.cloudflare.com](https://dash.cloudflare.com) খুলে লগইন করুন।
2. বাম মেনু থেকে **Workers & Pages** → **Create** → **Create Worker**।
3. নাম দিন: `tamim-downloader` → **Deploy** চাপুন।
4. এরপর **Edit code** চেপে আগের সব কোড মুছে ফেলুন এবং `cloudflare-worker/worker.js` ফাইলের পুরো কোড পেস্ট করে **Deploy** চাপুন।

> ব্যস! এইটুকু করলেই আপনার নিজস্ব ডাউনলোড পেজ **চালু হয়ে গেছে**—কোনো R2 বা কার্ড লাগবে না!

## ধাপ ২ (ঐচ্ছিক, কিন্তু দারুণ): শর্ট লিংক ও ডাউনলোড কাউন্টার (কার্ড লাগবে না)
1. মেনু থেকে **Storage & Databases** → **Workers KV** → **Create a namespace**।
2. নাম দিন: `tamim_links` → **Add**।
3. আপনার Worker-এর **Settings** → **Bindings** → **Add binding** → **KV namespace**:
   - Variable name: `LINKS_KV`
   - KV namespace: `tamim_links`
   - **Save / Deploy** চাপুন।
4. এতে লিংকগুলো ছোট হবে (`/d/x7k2p9`), আর প্রতিটি লিংকে কতবার ডাউনলোড হয়েছে তাও গুনবে!

## ধাপ ৩ (ঐচ্ছিক): নিরাপত্তা ও ছবি
Worker-এর **Settings** → **Variables and Secrets** → **Add**:
- `UPLOAD_SECRET` (Secret): আপনার পছন্দের একটি পাসওয়ার্ড (যাতে অন্য কেউ আপনার সার্ভার ব্যবহার করতে না পারে)
- `AVATAR_URL` (Variable): আপনার ছবির কোনো `https://` লিংক দিলে ডাউনলোড পেজে আপনার ছবি দেখাবে।

## ধাপ ৪: Tamim Downloader অ্যাপে কানেক্ট করুন
1. আপনার Worker URL কপি করুন (যেমন: `https://tamim-downloader.yourname.workers.dev`)।
2. **Tamim Downloader** অ্যাপ খুলে **সেটিংস** → **নিজস্ব Cloudflare সার্ভার** কার্ডে:
   - Worker URL বসান
   - (দিলে) `UPLOAD_SECRET` বসান
   - **সেভ করুন** এবং **কানেকশন টেস্ট** চাপুন!
3. **"কার্ড-ফ্রি ... মোডে সার্ভার সফলভাবে সংযুক্ত!"** দেখালেই কাজ শেষ।

> নোট: R2 কেবল তাদের জন্য যাদের কার্ড আছে। কার্ড-ফ্রি মোডে ফাইল স্বয়ংক্রিয়ভাবে দ্রুত ফ্রি হোস্টে আপলোড হবে, আর আপনার বন্ধু শুধু **আপনার নিজস্ব `workers.dev` লিংক ও ডার্ক-সায়ান পেজ** দেখতে পাবে!
