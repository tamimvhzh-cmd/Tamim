# Tamim Downloader — মোবাইল দিয়ে Cloudflare সেটআপ গাইড

এই গাইডটি অনুসরণ করলে আপনার নিজের নামে (যেমন `https://tamim-downloader.yourname.workers.dev/d/abc123`) এবং আপনার **ডার্ক অবসিডিয়ান + সায়ান ডিজাইনে** ডাউনলোড পেজ চালু হয়ে যাবে।

## ধাপ ১: Cloudflare অ্যাকাউন্ট ও R2 বাকেট তৈরি
1. ফোনের ব্রাউজারে [dash.cloudflare.com](https://dash.cloudflare.com) খুলে একটি ফ্রি অ্যাকাউন্ট তৈরি করুন (অথবা লগইন করুন)।
2. বাম মেনু থেকে **R2 Object Storage**-এ যান (প্রথমবার ফ্রি প্ল্যান অ্যাক্টিভেট করতে কার্ড ভেরিফিকেশন চাইতে পারে—মাসে ১০ GB পর্যন্ত চার্জ ০)।
3. **Create bucket** চেপে নাম দিন: `tamim-downloader` → **Create bucket**।

## ধাপ ২: Worker তৈরি ও কোড পেস্ট
1. মেনু থেকে **Workers & Pages** → **Create** → **Create Worker**।
2. নাম দিন: `tamim-downloader` → **Deploy** চাপুন।
3. এরপর **Edit code** চেপে আগের সব কোড মুছে ফেলুন এবং `cloudflare-worker/worker.js` ফাইলের পুরো কোড পেস্ট করে **Deploy** চাপুন।

## ধাপ ৩: R2 বাকেট ও সিক্রেট কী যুক্ত করা
1. ওই Worker-এর **Settings** → **Bindings** → **Add binding** → **R2 bucket** নির্বাচন করুন:
   - Variable name: `FILES_BUCKET`
   - R2 bucket: `tamim-downloader`
   - **Save / Deploy** চাপুন।
2. **Variables and Secrets** → **Add** (ঐচ্ছিক, নিরাপত্তার জন্য খুবই ভালো):
   - Name: `UPLOAD_SECRET`
   - Type: `Secret`
   - Value: আপনার পছন্দের একটি পাসওয়ার্ড (যেমন `tamim2026secret`)
3. চাইলে `AVATAR_URL` নামের একটি Variable-এ আপনার ছবির যেকোনো `https://` লিংক দিলে ডাউনলোড পেজে আপনার ছবি দেখাবে!

## ধাপ ৪: Tamim Downloader অ্যাপে কানেক্ট করুন
1. আপনার Worker URL কপি করুন (যেমন: `https://tamim-downloader.yourname.workers.dev`)।
2. **Tamim Downloader** অ্যাপ খুলে **সেটিংস** → **নিজস্ব Cloudflare সার্ভার** কার্ডে:
   - Worker URL বসান
   - আপনার `UPLOAD_SECRET` বসান
   - **সেভ ও টেস্ট** বাটনে চাপুন!
3. **"ক্লাউডফ্লেয়ার সার্ভার সফলভাবে সংযুক্ত!"** দেখালেই কাজ শেষ—এখন থেকে যেকোনো ছবি, ভিডিও, APK বা ফাইল আপলোড করলেই আপনার নিজের লিংক ও ডিজাইনে তৈরি হবে!

> নোট: Cloudflare Workers-এর ফ্রি প্ল্যানে একক ফাইলের সর্বোচ্চ আপলোড সাইজ **১০০ MB** পর্যন্ত।
