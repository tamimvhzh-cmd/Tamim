/**
 * Tamim Downloader — Cloudflare Worker + R2 Backend
 * Free custom-branded download links with Dark Obsidian & Electric Cyan design.
 *
 * Bindings required in Cloudflare Dashboard -> Worker -> Settings:
 *   1. R2 bucket binding named: FILES_BUCKET
 *   2. (Optional, recommended) Secret/Variable named: UPLOAD_SECRET
 *   3. (Optional) Variable named: BRAND_NAME   (defaults to "Tamim Downloader")
 *   4. (Optional) Variable named: AVATAR_URL   (optional direct image URL for brand logo)
 */

const TOKEN_CHARS = "abcdefghjkmnpqrstuvwxyz23456789";

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const path = url.pathname;
    const method = request.method.toUpperCase();
    const brandName = (env.BRAND_NAME || "Tamim Downloader").trim();
    const avatarUrl = (env.AVATAR_URL || "").trim();

    if (method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    try {
      // 1. Health check endpoint (used by Tamim Downloader app "Test Connection")
      if (path === "/api/health" && method === "GET") {
        const hasBucket = Boolean(env.FILES_BUCKET);
        const authRequired = Boolean(env.UPLOAD_SECRET && env.UPLOAD_SECRET.trim());
        const authOk = !authRequired || checkAuth(request, env);
        return jsonResponse({
          ok: hasBucket,
          brand: brandName,
          bucketBound: hasBucket,
          authRequired,
          authOk,
          message: !hasBucket
            ? "R2 বাকেট (FILES_BUCKET) যুক্ত করা হয়নি।"
            : !authOk
            ? "UPLOAD_SECRET মিলছে না।"
            : "ক্লাউডফ্লেয়ার সার্ভার সফলভাবে সংযুক্ত!",
        }, hasBucket ? 200 : 500);
      }

      // 2. Upload endpoint (used by Tamim Downloader Android app)
      if (path === "/api/upload" && method === "POST") {
        if (!env.FILES_BUCKET) {
          return jsonResponse({ ok: false, error: "FILES_BUCKET binding missing" }, 500);
        }
        if (!checkAuth(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized: ভুল সিক্রেট কী" }, 401);
        }

        const form = await request.formData();
        const file = form.get("file");
        if (!file || typeof file === "string") {
          return jsonResponse({ ok: false, error: "কোনো ফাইল পাওয়া যায়নি" }, 400);
        }

        const rawTitle = String(form.get("title") || file.name || "Shared File").trim();
        const originalFileName = sanitizeFileName(file.name || rawTitle || "file");
        const category = String(form.get("category") || "ফাইল").trim();
        const mimeType = file.type || "application/octet-stream";
        const expiryHoursRaw = form.get("expiryHours");
        const expiryHours = expiryHoursRaw ? Number(expiryHoursRaw) : 24;
        const maxDownloadsRaw = form.get("maxDownloads");
        const maxDownloads = maxDownloadsRaw && Number(maxDownloadsRaw) > 0 ? Math.floor(Number(maxDownloadsRaw)) : null;

        const token = await generateUniqueToken(env.FILES_BUCKET);
        const now = Date.now();
        const expiresAt =
          expiryHours > 0 && Number.isFinite(expiryHours)
            ? now + Math.floor(expiryHours * 3600 * 1000)
            : null;

        const sizeBytes = file.size || 0;
        const fileKey = `files/${token}`;
        const metaKey = `meta/${token}.json`;

        // Upload binary directly to Cloudflare R2
        await env.FILES_BUCKET.put(fileKey, file.stream(), {
          httpMetadata: {
            contentType: mimeType,
          },
          customMetadata: {
            originalFileName,
            title: rawTitle.slice(0, 140),
          },
        });

        const meta = {
          token,
          title: rawTitle.slice(0, 160),
          originalFileName,
          category,
          mimeType,
          sizeBytes,
          createdAt: now,
          expiresAt,
          maxDownloads,
          downloads: 0,
        };

        await env.FILES_BUCKET.put(metaKey, JSON.stringify(meta), {
          httpMetadata: { contentType: "application/json; charset=utf-8" },
        });

        const downloadPageUrl = `${url.origin}/d/${token}`;
        const directUrl = `${url.origin}/d/${token}?raw=1`;

        return jsonResponse({
          ok: true,
          token,
          downloadPageUrl,
          directUrl,
          sizeBytes,
          expiresAt,
          provider: brandName,
        });
      }

      // 3. Stats endpoint for refreshing live download count in the app
      if (path.startsWith("/api/stats/") && method === "GET") {
        const token = cleanToken(path.replace("/api/stats/", ""));
        const meta = await loadMeta(env.FILES_BUCKET, token);
        if (!meta) return jsonResponse({ ok: false, error: "Not found" }, 404);
        return jsonResponse({
          ok: true,
          token,
          downloads: meta.downloads || 0,
          expiresAt: meta.expiresAt,
          maxDownloads: meta.maxDownloads,
        });
      }

      // 4. Delete endpoint
      if (path.startsWith("/api/file/") && method === "DELETE") {
        if (!checkAuth(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }
        const token = cleanToken(path.replace("/api/file/", ""));
        if (!token) return jsonResponse({ ok: false, error: "Invalid token" }, 400);
        await env.FILES_BUCKET.delete(`files/${token}`);
        await env.FILES_BUCKET.delete(`meta/${token}.json`);
        return jsonResponse({ ok: true });
      }

      // 5. Public download page & binary download stream
      if (path.startsWith("/d/") && (method === "GET" || method === "HEAD")) {
        const token = cleanToken(path.slice(3).split("/")[0]);
        if (!token) {
          return htmlResponse(renderStatusPage(brandName, avatarUrl, "লিংক পাওয়া যায়নি", "সঠিক ডাউনলোড লিংক দেওয়া হয়নি।"), 404);
        }

        const meta = await loadMeta(env.FILES_BUCKET, token);
        if (!meta) {
          return htmlResponse(renderStatusPage(brandName, avatarUrl, "ফাইল পাওয়া যায়নি", "এই লিংকটি মুছে ফেলা হয়েছে অথবা ভুল।"), 404);
        }

        const now = Date.now();
        if (meta.expiresAt && meta.expiresAt <= now) {
          ctx.waitUntil(Promise.all([
            env.FILES_BUCKET.delete(`files/${token}`),
            env.FILES_BUCKET.delete(`meta/${token}.json`),
          ]));
          return htmlResponse(renderStatusPage(brandName, avatarUrl, "লিংকের মেয়াদ শেষ", `"${meta.title}" ফাইলটির ডাউনলোড মেয়াদ শেষ হয়ে গেছে।`), 410);
        }

        if (meta.maxDownloads && (meta.downloads || 0) >= meta.maxDownloads) {
          return htmlResponse(renderStatusPage(brandName, avatarUrl, "ডাউনলোড সীমা পূর্ণ", `এই লিংকটি সর্বোচ্চ ${meta.maxDownloads} বার ডাউনলোড করা হয়েছে।`), 410);
        }

        const isRaw = url.searchParams.get("raw") === "1" || url.searchParams.get("download") === "1";
        const isInlinePreview = url.searchParams.get("preview") === "1";

        if (isRaw || isInlinePreview) {
          return serveR2File(request, env, ctx, token, meta, isInlinePreview, method === "HEAD");
        }

        return htmlResponse(renderDownloadPage(brandName, avatarUrl, meta, url.origin), 200, method === "HEAD");
      }

      // 6. Branded Home Page
      if (path === "/" || path === "/index.html") {
        return htmlResponse(renderHomePage(brandName, avatarUrl), 200, method === "HEAD");
      }

      return htmlResponse(renderStatusPage(brandName, avatarUrl, "পেজ পাওয়া যায়নি", "এই ঠিকানাটি এখানে নেই।"), 404);
    } catch (err) {
      return jsonResponse({ ok: false, error: String(err?.message || err) }, 500);
    }
  },
};

async function serveR2File(request, env, ctx, token, meta, isPreview, headOnly) {
  const fileKey = `files/${token}`;
  const rangeHeader = request.headers.get("range");
  const totalSize = meta.sizeBytes || 0;

  let r2Options = undefined;
  let status = 200;
  let rangeStart = 0;
  let rangeEnd = totalSize > 0 ? totalSize - 1 : 0;

  if (rangeHeader && rangeHeader.startsWith("bytes=") && totalSize > 0) {
    const [startStr, endStr] = rangeHeader.replace("bytes=", "").split(",")[0].trim().split("-");
    const parsedStart = startStr ? Number(startStr) : NaN;
    const parsedEnd = endStr ? Number(endStr) : NaN;
    if (!Number.isNaN(parsedStart)) {
      rangeStart = Math.max(0, Math.min(parsedStart, totalSize - 1));
      rangeEnd = !Number.isNaN(parsedEnd) ? Math.min(parsedEnd, totalSize - 1) : totalSize - 1;
      const length = rangeEnd - rangeStart + 1;
      r2Options = { range: { offset: rangeStart, length } };
      status = 206;
    }
  }

  const object = await env.FILES_BUCKET.get(fileKey, r2Options);
  if (!object) {
    return htmlResponse(renderStatusPage(env.BRAND_NAME || "Tamim Downloader", env.AVATAR_URL || "", "ফাইল অনুপলব্ধ", "স্টোরেজ থেকে ফাইলটি পড়া যাচ্ছে না।"), 404);
  }

  const safeName = sanitizeFileName(meta.originalFileName || "file").replace(/"/g, "");
  const encodedName = encodeURIComponent(safeName);
  const headers = new Headers();
  headers.set("Content-Type", meta.mimeType || object.httpMetadata?.contentType || "application/octet-stream");
  headers.set("Accept-Ranges", "bytes");
  headers.set("Cache-Control", "no-store");
  headers.set("X-Content-Type-Options", "nosniff");

  if (isPreview) {
    headers.set("Content-Disposition", `inline; filename="${safeName}"`);
  } else {
    headers.set("Content-Disposition", `attachment; filename="${safeName}"; filename*=UTF-8''${encodedName}`);
  }

  if (status === 206) {
    headers.set("Content-Range", `bytes ${rangeStart}-${rangeEnd}/${totalSize}`);
    headers.set("Content-Length", String(rangeEnd - rangeStart + 1));
  } else if (object.size) {
    headers.set("Content-Length", String(object.size));
  }

  // Count real downloads asynchronously (ignore inline preview & non-zero range seeks)
  if (!headOnly && !isPreview && rangeStart === 0) {
    ctx.waitUntil((async () => {
      try {
        const updated = { ...meta, downloads: (meta.downloads || 0) + 1 };
        await env.FILES_BUCKET.put(`meta/${token}.json`, JSON.stringify(updated), {
          httpMetadata: { contentType: "application/json; charset=utf-8" },
        });
      } catch (_) {}
    })());
  }

  return new Response(headOnly ? null : object.body, { status, headers });
}

function checkAuth(request, env) {
  const secret = (env.UPLOAD_SECRET || "").trim();
  if (!secret) return true;
  const header = request.headers.get("authorization") || "";
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : header.trim();
  return token === secret;
}

async function loadMeta(bucket, token) {
  if (!bucket || !token) return null;
  const obj = await bucket.get(`meta/${token}.json`);
  if (!obj) return null;
  try {
    return await obj.json();
  } catch (_) {
    return null;
  }
}

async function generateUniqueToken(bucket) {
  for (let i = 0; i < 8; i++) {
    let token = "";
    const bytes = new Uint8Array(6);
    crypto.getRandomValues(bytes);
    for (let j = 0; j < bytes.length; j++) {
      token += TOKEN_CHARS[bytes[j] % TOKEN_CHARS.length];
    }
    const existing = await bucket.head(`meta/${token}.json`);
    if (!existing) return token;
  }
  return crypto.randomUUID().slice(0, 8);
}

function cleanToken(raw) {
  return String(raw || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 24);
}

function sanitizeFileName(raw) {
  const cleaned = String(raw || "file").replace(/[\\/:*?"<>|\r\n]+/g, "_").trim();
  return cleaned || "shared_file";
}

function escapeHtml(str) {
  return String(str || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return "0 B";
  const units = ["B", "KB", "MB", "GB"];
  const idx = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  return idx === 0 ? `${bytes} B` : `${(bytes / Math.pow(1024, idx)).toFixed(1)} ${units[idx]}`;
}

function formatRemaining(expiresAt) {
  if (!expiresAt) return "স্থায়ী লিংক";
  const diff = expiresAt - Date.now();
  if (diff <= 0) return "মেয়াদ শেষ";
  const mins = Math.floor(diff / 60000);
  const hrs = Math.floor(mins / 60);
  const days = Math.floor(hrs / 24);
  if (days >= 1) return `${days} দিন ${hrs % 24} ঘণ্টা বাকি`;
  if (hrs >= 1) return `${hrs} ঘণ্টা ${mins % 60} মি বাকি`;
  return `${Math.max(1, mins)} মি বাকি`;
}

function corsHeaders() {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
  };
}

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...corsHeaders(),
    },
  });
}

function htmlResponse(html, status = 200, headOnly = false) {
  return new Response(headOnly ? null : html, {
    status,
    headers: {
      "Content-Type": "text/html; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });
}

function renderAvatar(brandName, avatarUrl) {
  if (avatarUrl && avatarUrl.startsWith("https://")) {
    return `<img class="avatar" src="${escapeHtml(avatarUrl)}" alt="${escapeHtml(brandName)}" />`;
  }
  const initial = escapeHtml((brandName || "T").trim().charAt(0).toUpperCase());
  return `<div class="avatar avatar-fallback">${initial}</div>`;
}

function renderShell(brandName, avatarUrl, title, content) {
  return `<!DOCTYPE html>
<html lang="bn">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>${escapeHtml(title)} · ${escapeHtml(brandName)}</title>
  <link rel="preconnect" href="https://fonts.googleapis.com" />
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin />
  <link href="https://fonts.googleapis.com/css2?family=Hind+Siliguri:wght@400;500;600;700&family=Space+Grotesk:wght@600;700&family=JetBrains+Mono:wght@500&display=swap" rel="stylesheet" />
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      min-height: 100vh;
      background:
        radial-gradient(circle at 88% 10%, rgba(0, 229, 255, 0.16), transparent 42%),
        radial-gradient(circle at 12% 92%, rgba(99, 102, 241, 0.18), transparent 44%),
        #070B12;
      color: #F1F5F9;
      font-family: "Hind Siliguri", "Space Grotesk", system-ui, sans-serif;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 20px;
    }
    .card {
      width: 100%;
      max-width: 460px;
      background: rgba(15, 22, 35, 0.92);
      backdrop-filter: blur(16px);
      border: 1px solid rgba(0, 229, 255, 0.25);
      border-radius: 26px;
      padding: 26px;
      box-shadow: 0 28px 80px rgba(0, 0, 0, 0.65), 0 0 0 1px rgba(255, 255, 255, 0.03) inset;
    }
    .brand-row {
      display: flex;
      align-items: center;
      gap: 12px;
      margin-bottom: 20px;
    }
    .avatar {
      width: 46px;
      height: 46px;
      border-radius: 50%;
      object-fit: cover;
      border: 2px solid #00E5FF;
      box-shadow: 0 0 18px rgba(0, 229, 255, 0.35);
      flex-shrink: 0;
    }
    .avatar-fallback {
      display: flex;
      align-items: center;
      justify-content: center;
      font-family: "Space Grotesk", sans-serif;
      font-size: 20px;
      font-weight: 700;
      color: #04101A;
      background: linear-gradient(135deg, #00E5FF, #6366F1);
    }
    .brand-name {
      font-family: "Space Grotesk", sans-serif;
      font-size: 17px;
      font-weight: 700;
      color: #F1F5F9;
      line-height: 1.2;
    }
    .brand-badge {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      font-size: 12px;
      color: #7CF3FF;
      margin-top: 2px;
    }
    .live-dot {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: #10B981;
      box-shadow: 0 0 10px #10B981;
      animation: pulse 1.8s infinite;
    }
    @keyframes pulse {
      0%, 100% { opacity: 1; transform: scale(1); }
      50% { opacity: 0.45; transform: scale(1.25); }
    }
    .preview-box {
      width: 100%;
      border-radius: 18px;
      overflow: hidden;
      margin-bottom: 18px;
      background: #0F172A;
      border: 1px solid #243249;
      max-height: 260px;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .preview-box img, .preview-box video {
      width: 100%;
      max-height: 260px;
      object-fit: cover;
      display: block;
    }
    h1 {
      font-size: 22px;
      line-height: 1.3;
      color: #F8FAFC;
      margin-bottom: 6px;
      word-break: break-word;
    }
    .filename {
      font-family: "JetBrains Mono", monospace;
      font-size: 12px;
      color: #94A3B8;
      margin-bottom: 18px;
      word-break: break-all;
    }
    .sub {
      color: #94A3B8;
      font-size: 14px;
      line-height: 1.6;
      margin-bottom: 20px;
    }
    .stats-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
      margin-bottom: 20px;
    }
    .stat {
      background: #172133;
      border: 1px solid #243249;
      border-radius: 14px;
      padding: 11px 13px;
    }
    .stat-label {
      font-size: 11px;
      color: #94A3B8;
      margin-bottom: 3px;
    }
    .stat-value {
      font-size: 14px;
      font-weight: 700;
      color: #F1F5F9;
      word-break: break-word;
    }
    .stat-value.cyan { color: #00E5FF; }
    .stat-value.green { color: #6EE7B7; }
    .btn {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 9px;
      width: 100%;
      text-decoration: none;
      background: linear-gradient(135deg, #00E5FF 0%, #0EA5E9 100%);
      color: #04101A;
      font-weight: 700;
      font-size: 16px;
      padding: 15px 20px;
      border-radius: 16px;
      box-shadow: 0 12px 30px rgba(0, 229, 255, 0.3);
      transition: transform 0.15s ease, box-shadow 0.15s ease;
    }
    .btn:active { transform: scale(0.98); }
    .footer {
      margin-top: 18px;
      text-align: center;
      font-size: 12px;
      color: #64748B;
    }
  </style>
</head>
<body>
  <div class="card">
    <div class="brand-row">
      ${renderAvatar(brandName, avatarUrl)}
      <div>
        <div class="brand-name">${escapeHtml(brandName)}</div>
        <div class="brand-badge"><span class="live-dot"></span> অফিসিয়াল ডাউনলোড সার্ভার</div>
      </div>
    </div>
    ${content}
    <div class="footer">Powered by ${escapeHtml(brandName)} · নিরাপদ ডাইরেক্ট ডাউনলোড</div>
  </div>
</body>
</html>`;
}

function renderDownloadPage(brandName, avatarUrl, meta, origin) {
  const mime = String(meta.mimeType || "").toLowerCase();
  let previewHtml = "";
  if (mime.startsWith("image/")) {
    previewHtml = `<div class="preview-box"><img src="${escapeHtml(origin)}/d/${escapeHtml(meta.token)}?preview=1" alt="${escapeHtml(meta.title)}" /></div>`;
  } else if (mime.startsWith("video/")) {
    previewHtml = `<div class="preview-box"><video controls preload="metadata" src="${escapeHtml(origin)}/d/${escapeHtml(meta.token)}?preview=1"></video></div>`;
  }

  const dlText = meta.maxDownloads ? `${meta.downloads || 0} / ${meta.maxDownloads} বার` : `${meta.downloads || 0} বার`;

  return renderShell(
    brandName,
    avatarUrl,
    meta.title,
    `${previewHtml}
    <h1>${escapeHtml(meta.title)}</h1>
    <div class="filename">${escapeHtml(meta.originalFileName)}</div>
    <div class="stats-grid">
      <div class="stat"><div class="stat-label">ধরন</div><div class="stat-value cyan">${escapeHtml(meta.category || "ফাইল")}</div></div>
      <div class="stat"><div class="stat-label">ফাইল সাইজ</div><div class="stat-value">${escapeHtml(formatBytes(meta.sizeBytes))}</div></div>
      <div class="stat"><div class="stat-label">মোট ডাউনলোড</div><div class="stat-value green">${escapeHtml(dlText)}</div></div>
      <div class="stat"><div class="stat-label">মেয়াদ</div><div class="stat-value">${escapeHtml(formatRemaining(meta.expiresAt))}</div></div>
    </div>
    <a class="btn" href="/d/${escapeHtml(meta.token)}?raw=1" download>
      <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>
      ডাউনলোড করুন (${escapeHtml(formatBytes(meta.sizeBytes))})
    </a>`
  );
}

function renderStatusPage(brandName, avatarUrl, heading, message) {
  return renderShell(
    brandName,
    avatarUrl,
    heading,
    `<h1>${escapeHtml(heading)}</h1>
    <p class="sub">${escapeHtml(message)}</p>
    <a class="btn" href="/">হোম পেজে যান</a>`
  );
}

function renderHomePage(brandName, avatarUrl) {
  return renderShell(
    brandName,
    avatarUrl,
    "হোম",
    `<h1>${escapeHtml(brandName)}</h1>
    <p class="sub">এই সার্ভারটি সরাসরি আপনার বন্ধুদের সাথে ছবি, ভিডিও, APK ও যেকোনো ফাইল নিরাপদে শেয়ার করার জন্য তৈরি। ফাইল ডাউনলোড করতে আপনার পাওয়া লিংকটি খুলুন।</p>
    <div class="stats-grid">
      <div class="stat"><div class="stat-label">স্ট্যাটাস</div><div class="stat-value green">অনলাইন</div></div>
      <div class="stat"><div class="stat-label">স্পিড</div><div class="stat-value cyan">হাই স্পিড</div></div>
    </div>`
  );
}
