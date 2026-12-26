/**
 * Tamim Downloader — Cloudflare Worker Backend (Zero-Card Ready!)
 *
 * Works in 3 automatic modes — NO CREDIT CARD REQUIRED for Modes 1 & 2!
 *
 *   Mode 1 (Stateless Branded — ZERO bindings, NO card):
 *     Just paste this code and click Deploy! Every link uses your own
 *     *.workers.dev URL and Dark Obsidian + Electric Cyan download page.
 *
 *   Mode 2 (KV Branded — Recommended, NO card):
 *     Bind a free Workers KV namespace named: LINKS_KV
 *     Gives you short links (/d/abc123), live download counters, and
 *     delete/expiry controls — 100% free with zero card required.
 *
 *   Mode 3 (R2 Storage — Optional, only if you already have R2 enabled):
 *     Bind an R2 bucket named: FILES_BUCKET
 *     Stores uploaded file binaries directly inside your own R2 bucket.
 *
 * Optional Variables / Secrets (Worker -> Settings -> Variables and Secrets):
 *   - UPLOAD_SECRET : Secret password so only your app can create links
 *   - BRAND_NAME    : Defaults to "Tamim Downloader"
 *   - AVATAR_URL    : Optional https:// image URL for your profile photo
 */

const TOKEN_CHARS = "abcdefghjkmnpqrstuvwxyz23456789";

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const path = url.pathname;
    const method = request.method.toUpperCase();
    const brandName = (env.BRAND_NAME || "Tamim Downloader").trim();
    const avatarUrl = (env.AVATAR_URL || "").trim();
    const storageMode = getStorageMode(env);

    if (method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    try {
      // 1. Health check endpoint (used by Tamim Downloader app "কানেকশন টেস্ট")
      if (path === "/api/health" && method === "GET") {
        const authRequired = Boolean(env.UPLOAD_SECRET && env.UPLOAD_SECRET.trim());
        const authOk = !authRequired || checkAuth(request, env);

        const modeMessage =
          storageMode === "r2"
            ? "R2 স্টোরেজসহ সার্ভার সফলভাবে সংযুক্ত!"
            : storageMode === "kv_branded"
            ? "কার্ড-ফ্রি KV মোডে সার্ভার সফলভাবে সংযুক্ত! (শর্ট লিংক ও কাউন্টার চালু)"
            : "কার্ড-ফ্রি ব্র্যান্ডেড মোডে সার্ভার সফলভাবে সংযুক্ত!";

        return jsonResponse({
          ok: true,
          brand: brandName,
          storageMode,
          bucketBound: Boolean(env.FILES_BUCKET),
          kvBound: Boolean(env.LINKS_KV),
          authRequired,
          authOk,
          message: !authOk ? "UPLOAD_SECRET মিলছে না।" : modeMessage,
        }, 200);
      }

      // 2. Register a branded link (Zero-Card mode — file already uploaded to fast public host)
      if (path === "/api/register" && method === "POST") {
        if (!checkAuth(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized: ভুল সিক্রেট কী" }, 401);
        }

        const payload = await request.json().catch(() => null);
        if (!payload || typeof payload !== "object") {
          return jsonResponse({ ok: false, error: "অবৈধ JSON ডেটা" }, 400);
        }

        const targetUrl = String(payload.targetUrl || "").trim();
        if (!isAllowedProxyUrl(targetUrl)) {
          return jsonResponse({ ok: false, error: "এই ফাইল হোস্টটি অনুমোদিত নয়।" }, 400);
        }

        const rawTitle = String(payload.title || payload.originalFileName || "Shared File").trim().slice(0, 140);
        const originalFileName = sanitizeFileName(payload.originalFileName || rawTitle || "file").slice(0, 160);
        const category = String(payload.category || "ফাইল").trim().slice(0, 30);
        const mimeType = String(payload.mimeType || "application/octet-stream").trim().slice(0, 100);
        const sizeBytes = Math.max(0, Math.floor(Number(payload.sizeBytes) || 0));
        const expiryHoursRaw = Number(payload.expiryHours);
        const now = Date.now();
        const expiresAt =
          Number.isFinite(expiryHoursRaw) && expiryHoursRaw > 0
            ? now + Math.floor(expiryHoursRaw * 3600 * 1000)
            : null;
        const maxDownloadsRaw = Number(payload.maxDownloads);
        const maxDownloads =
          Number.isFinite(maxDownloadsRaw) && maxDownloadsRaw > 0
            ? Math.floor(maxDownloadsRaw)
            : null;

        // If KV or R2 is bound, save metadata and return a short 6-character link (/d/abc123)
        if (env.LINKS_KV || env.FILES_BUCKET) {
          const token = await generateUniqueToken(env);
          const meta = {
            token,
            title: rawTitle,
            originalFileName,
            category,
            mimeType,
            sizeBytes,
            targetUrl,
            createdAt: now,
            expiresAt,
            maxDownloads,
            downloads: 0,
            isExternal: true,
          };
          await saveMeta(env, token, meta);
          const downloadPageUrl = `${url.origin}/d/${token}`;
          return jsonResponse({
            ok: true,
            token,
            downloadPageUrl,
            directUrl: `${downloadPageUrl}?raw=1`,
            sizeBytes,
            expiresAt,
            provider: brandName,
            storageMode,
          });
        }

        // Stateless fallback (ZERO bindings, NO card required!)
        const compact = {
          t: rawTitle,
          f: originalFileName,
          c: category,
          m: mimeType,
          s: sizeBytes,
          u: targetUrl,
          e: expiresAt || 0,
          x: maxDownloads || 0,
        };
        const encoded = encodeBase64Url(JSON.stringify(compact));
        const sig = await signStateless(encoded, env);
        const token = sig ? `s.${encoded}.${sig}` : `s.${encoded}`;
        const downloadPageUrl = `${url.origin}/d/${token}`;

        return jsonResponse({
          ok: true,
          token,
          downloadPageUrl,
          directUrl: `${downloadPageUrl}?raw=1`,
          sizeBytes,
          expiresAt,
          provider: brandName,
          storageMode: "stateless_branded",
        });
      }

      // 3. Direct upload endpoint (uses R2 if bound; otherwise seamlessly works in Zero-Card mode too!)
      if (path === "/api/upload" && method === "POST") {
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
        const maxDownloads =
          maxDownloadsRaw && Number(maxDownloadsRaw) > 0 ? Math.floor(Number(maxDownloadsRaw)) : null;

        const now = Date.now();
        const expiresAt =
          expiryHours > 0 && Number.isFinite(expiryHours)
            ? now + Math.floor(expiryHours * 3600 * 1000)
            : null;
        const sizeBytes = file.size || 0;

        // If R2 is bound, store directly in R2
        if (env.FILES_BUCKET) {
          const token = await generateUniqueToken(env);
          await env.FILES_BUCKET.put(`files/${token}`, file.stream(), {
            httpMetadata: { contentType: mimeType },
            customMetadata: { originalFileName, title: rawTitle.slice(0, 140) },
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
            isExternal: false,
          };
          await saveMeta(env, token, meta);

          const downloadPageUrl = `${url.origin}/d/${token}`;
          return jsonResponse({
            ok: true,
            token,
            downloadPageUrl,
            directUrl: `${downloadPageUrl}?raw=1`,
            sizeBytes,
            expiresAt,
            provider: brandName,
            storageMode: "r2",
          });
        }

        // Zero-Card fallback for /api/upload (works with BOTH old & new APK builds!)
        const relayed = await relayFileToExternalHost(file, originalFileName, mimeType, expiryHours);
        const effectiveExpiresAt = relayed.effectiveExpiryMillis
          ? now + relayed.effectiveExpiryMillis
          : expiresAt;

        if (env.LINKS_KV) {
          const token = await generateUniqueToken(env);
          const meta = {
            token,
            title: rawTitle.slice(0, 160),
            originalFileName,
            category,
            mimeType,
            sizeBytes,
            targetUrl: relayed.targetUrl,
            createdAt: now,
            expiresAt: effectiveExpiresAt,
            maxDownloads,
            downloads: 0,
            isExternal: true,
          };
          await saveMeta(env, token, meta);
          const downloadPageUrl = `${url.origin}/d/${token}`;
          return jsonResponse({
            ok: true,
            token,
            downloadPageUrl,
            directUrl: `${downloadPageUrl}?raw=1`,
            sizeBytes,
            expiresAt: effectiveExpiresAt,
            provider: brandName,
            storageMode: "kv_branded",
          });
        }

        const compact = {
          t: rawTitle.slice(0, 140),
          f: originalFileName.slice(0, 160),
          c: category.slice(0, 30),
          m: mimeType.slice(0, 100),
          s: sizeBytes,
          u: relayed.targetUrl,
          e: effectiveExpiresAt || 0,
          x: maxDownloads || 0,
        };
        const encoded = encodeBase64Url(JSON.stringify(compact));
        const sig = await signStateless(encoded, env);
        const token = sig ? `s.${encoded}.${sig}` : `s.${encoded}`;
        const downloadPageUrl = `${url.origin}/d/${token}`;

        return jsonResponse({
          ok: true,
          token,
          downloadPageUrl,
          directUrl: `${downloadPageUrl}?raw=1`,
          sizeBytes,
          expiresAt: effectiveExpiresAt,
          provider: brandName,
          storageMode: "stateless_branded",
        });
      }

      // 4. Stats endpoint
      if (path.startsWith("/api/stats/") && method === "GET") {
        const token = cleanToken(path.slice("/api/stats/".length));
        const meta = await resolveMeta(env, token);
        if (!meta) return jsonResponse({ ok: false, error: "Not found" }, 404);
        return jsonResponse({
          ok: true,
          token,
          downloads: meta.downloads || 0,
          expiresAt: meta.expiresAt,
          maxDownloads: meta.maxDownloads,
        });
      }

      // 5. Delete endpoint
      if (path.startsWith("/api/file/") && method === "DELETE") {
        if (!checkAuth(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }
        const token = cleanToken(path.slice("/api/file/".length));
        if (!token || token.startsWith("s.")) {
          return jsonResponse({ ok: false, error: "এই লিংকটি স্টোরেজে সংরক্ষিত নয়" }, 400);
        }
        await deleteMetaAndFile(env, token);
        return jsonResponse({ ok: true });
      }

      // 6. Public branded download page & binary stream
      if (path.startsWith("/d/") && (method === "GET" || method === "HEAD")) {
        const rawSegment = path.slice(3).split("/")[0];
        const token = cleanToken(rawSegment);
        if (!token) {
          return htmlResponse(renderStatusPage(brandName, avatarUrl, "লিংক পাওয়া যায়নি", "সঠিক ডাউনলোড লিংক দেওয়া হয়নি।"), 404);
        }

        const meta = await resolveMeta(env, token);
        if (!meta) {
          return htmlResponse(renderStatusPage(brandName, avatarUrl, "ফাইল পাওয়া যায়নি", "এই লিংকটি মুছে ফেলা হয়েছে অথবা ভুল।"), 404);
        }

        const now = Date.now();
        if (meta.expiresAt && meta.expiresAt <= now) {
          if (!token.startsWith("s.")) {
            ctx.waitUntil(deleteMetaAndFile(env, token));
          }
          return htmlResponse(
            renderStatusPage(brandName, avatarUrl, "লিংকের মেয়াদ শেষ", `"${meta.title}" ফাইলটির ডাউনলোড মেয়াদ শেষ হয়ে গেছে।`),
            410
          );
        }

        if (meta.maxDownloads && !token.startsWith("s.") && (meta.downloads || 0) >= meta.maxDownloads) {
          return htmlResponse(
            renderStatusPage(brandName, avatarUrl, "ডাউনলোড সীমা পূর্ণ", `এই লিংকটি সর্বোচ্চ ${meta.maxDownloads} বার ডাউনলোড করা হয়েছে।`),
            410
          );
        }

        const isRaw = url.searchParams.get("raw") === "1" || url.searchParams.get("download") === "1";
        const isInlinePreview = url.searchParams.get("preview") === "1";

        if (isRaw || isInlinePreview) {
          if (meta.targetUrl) {
            return serveExternalFile(request, env, ctx, token, meta, isInlinePreview, method === "HEAD");
          }
          return serveR2File(request, env, ctx, token, meta, isInlinePreview, method === "HEAD");
        }

        return htmlResponse(renderDownloadPage(brandName, avatarUrl, meta, url.origin, token.startsWith("s.")), 200, method === "HEAD");
      }

      // 7. Branded home page
      if (path === "/" || path === "/index.html") {
        return htmlResponse(renderHomePage(brandName, avatarUrl, storageMode), 200, method === "HEAD");
      }

      return htmlResponse(renderStatusPage(brandName, avatarUrl, "পেজ পাওয়া যায়নি", "এই ঠিকানাটি এখানে নেই।"), 404);
    } catch (err) {
      return jsonResponse({ ok: false, error: String(err?.message || err) }, 500);
    }
  },
};

function getStorageMode(env) {
  if (env.FILES_BUCKET) return "r2";
  if (env.LINKS_KV) return "kv_branded";
  return "stateless_branded";
}

function isAllowedProxyUrl(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== "https:") return false;
    const host = parsed.hostname.toLowerCase();
    return (
      host === "litter.catbox.moe" ||
      host === "files.catbox.moe" ||
      host === "tmpfiles.org" ||
      host === "gofile.io" ||
      host.endsWith(".gofile.io")
    );
  } catch (_) {
    return false;
  }
}

function isDirectBinaryHost(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    const host = parsed.hostname.toLowerCase();
    return (
      host === "litter.catbox.moe" ||
      host === "files.catbox.moe" ||
      (host === "tmpfiles.org" && parsed.pathname.startsWith("/dl/"))
    );
  } catch (_) {
    return false;
  }
}

async function relayFileToExternalHost(file, safeName, mimeType, expiryHours) {
  const bytes = await file.arrayBuffer();
  if (!bytes || bytes.byteLength <= 0) {
    throw new Error("ফাইলটি খালি (0 বাইট)।");
  }
  const timeParam =
    expiryHours <= 1 ? "1h" : expiryHours <= 12 ? "12h" : expiryHours <= 24 ? "24h" : "72h";
  const litterboxMillis =
    timeParam === "1h"
      ? 3600000
      : timeParam === "12h"
      ? 43200000
      : timeParam === "24h"
      ? 86400000
      : 259200000;

  const tryLitterbox = async () => {
    const fd = new FormData();
    fd.append("reqtype", "fileupload");
    fd.append("time", timeParam);
    fd.append("fileToUpload", new Blob([bytes], { type: mimeType }), safeName);
    const res = await fetch("https://litterbox.catbox.moe/resources/internals/api.php", {
      method: "POST",
      headers: { "User-Agent": "TamimDownloader-Worker/1.0" },
      body: fd,
    });
    const text = (await res.text()).trim();
    if (!res.ok || !text.startsWith("https://")) {
      throw new Error(`Litterbox HTTP ${res.status}`);
    }
    return { targetUrl: text, effectiveExpiryMillis: litterboxMillis };
  };

  const tryCatbox = async () => {
    const fd = new FormData();
    fd.append("reqtype", "fileupload");
    fd.append("fileToUpload", new Blob([bytes], { type: mimeType }), safeName);
    const res = await fetch("https://catbox.moe/user/api.php", {
      method: "POST",
      headers: { "User-Agent": "TamimDownloader-Worker/1.0" },
      body: fd,
    });
    const text = (await res.text()).trim();
    if (!res.ok || !text.startsWith("https://")) {
      throw new Error(`Catbox HTTP ${res.status}`);
    }
    return { targetUrl: text, effectiveExpiryMillis: null };
  };

  const tryTmpFiles = async () => {
    const fd = new FormData();
    fd.append("file", new Blob([bytes], { type: mimeType }), safeName);
    const res = await fetch("https://tmpfiles.org/api/v1/upload", {
      method: "POST",
      headers: { "User-Agent": "TamimDownloader-Worker/1.0" },
      body: fd,
    });
    const json = await res.json().catch(() => null);
    const pageUrl = json?.data?.url || "";
    if (!res.ok || !pageUrl.startsWith("http")) {
      throw new Error(`TmpFiles HTTP ${res.status}`);
    }
    const httpsUrl = pageUrl.replace(/^http:\/\//i, "https://");
    const directUrl = httpsUrl.includes("tmpfiles.org/dl/")
      ? httpsUrl
      : httpsUrl.replace(/^https:\/\/tmpfiles\.org\//i, "https://tmpfiles.org/dl/");
    return { targetUrl: directUrl, effectiveExpiryMillis: 3600000 };
  };

  const isPermanent = !Number.isFinite(expiryHours) || expiryHours <= 0;
  const attempts = isPermanent
    ? [tryCatbox, tryLitterbox, tryTmpFiles]
    : [tryLitterbox, tryTmpFiles, tryCatbox];

  let lastErr = "আপলোড ব্যর্থ হয়েছে";
  for (const fn of attempts) {
    try {
      return await fn();
    } catch (e) {
      lastErr = String(e?.message || e);
    }
  }
  throw new Error(`ফাইল হোস্টে আপলোড করা যায়নি (${lastErr})`);
}

async function serveExternalFile(request, env, ctx, token, meta, isPreview, headOnly) {
  if (!isAllowedProxyUrl(meta.targetUrl)) {
    return htmlResponse(renderStatusPage(env.BRAND_NAME || "Tamim Downloader", env.AVATAR_URL || "", "লিংক ব্লক করা হয়েছে", "অনুমোদিত নয় এমন উৎস।"), 403);
  }

  // Record click/download asynchronously for stored KV/R2 tokens
  const rangeHeader = request.headers.get("range");
  const isInitialRequest = !rangeHeader || rangeHeader.startsWith("bytes=0-");
  if (!headOnly && !isPreview && !token.startsWith("s.") && isInitialRequest) {
    ctx.waitUntil(incrementDownloads(env, token, meta));
  }

  // Webpage hosts like GoFile redirect cleanly instead of proxying HTML
  if (!isDirectBinaryHost(meta.targetUrl)) {
    return Response.redirect(meta.targetUrl, 302);
  }

  const upstreamHeaders = new Headers({
    "User-Agent": "TamimDownloader-Worker/1.0",
  });
  if (rangeHeader) {
    upstreamHeaders.set("Range", rangeHeader);
  }

  const upstream = await fetch(meta.targetUrl, {
    method: headOnly ? "HEAD" : "GET",
    headers: upstreamHeaders,
    redirect: "follow",
  });

  if (!upstream.ok && upstream.status !== 206) {
    return htmlResponse(
      renderStatusPage(
        env.BRAND_NAME || "Tamim Downloader",
        env.AVATAR_URL || "",
        "ফাইল পাওয়া যায়নি",
        "মূল ফাইলটির মেয়াদ শেষ হয়েছে বা সরিয়ে ফেলা হয়েছে।"
      ),
      404
    );
  }

  const safeName = sanitizeFileName(meta.originalFileName || "file").replace(/"/g, "");
  const encodedName = encodeURIComponent(safeName);
  const headers = new Headers();
  headers.set(
    "Content-Type",
    upstream.headers.get("content-type") || meta.mimeType || "application/octet-stream"
  );
  headers.set("Accept-Ranges", upstream.headers.get("accept-ranges") || "bytes");
  headers.set("Cache-Control", "no-store");
  headers.set("X-Content-Type-Options", "nosniff");

  const contentLength = upstream.headers.get("content-length");
  if (contentLength) headers.set("Content-Length", contentLength);
  const contentRange = upstream.headers.get("content-range");
  if (contentRange) headers.set("Content-Range", contentRange);

  if (isPreview) {
    headers.set("Content-Disposition", `inline; filename="${safeName}"`);
  } else {
    headers.set("Content-Disposition", `attachment; filename="${safeName}"; filename*=UTF-8''${encodedName}`);
  }

  return new Response(headOnly ? null : upstream.body, {
    status: upstream.status,
    headers,
  });
}

async function serveR2File(request, env, ctx, token, meta, isPreview, headOnly) {
  if (!env.FILES_BUCKET) {
    return htmlResponse(renderStatusPage(env.BRAND_NAME || "Tamim Downloader", env.AVATAR_URL || "", "ফাইল অনুপলব্ধ", "স্টোরেজ পাওয়া যায়নি।"), 404);
  }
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
      r2Options = { range: { offset: rangeStart, length: rangeEnd - rangeStart + 1 } };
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
  headers.set(
    "Content-Disposition",
    isPreview
      ? `inline; filename="${safeName}"`
      : `attachment; filename="${safeName}"; filename*=UTF-8''${encodedName}`
  );

  if (status === 206) {
    headers.set("Content-Range", `bytes ${rangeStart}-${rangeEnd}/${totalSize}`);
    headers.set("Content-Length", String(rangeEnd - rangeStart + 1));
  } else if (object.size) {
    headers.set("Content-Length", String(object.size));
  }

  if (!headOnly && !isPreview && rangeStart === 0) {
    ctx.waitUntil(incrementDownloads(env, token, meta));
  }

  return new Response(headOnly ? null : object.body, { status, headers });
}

async function saveMeta(env, token, meta) {
  const json = JSON.stringify(meta);
  if (env.LINKS_KV) {
    const opts = {};
    if (meta.expiresAt) {
      const ttl = Math.max(60, Math.floor((meta.expiresAt - Date.now()) / 1000) + 300);
      opts.expirationTtl = ttl;
    }
    await env.LINKS_KV.put(`meta:${token}`, json, opts);
    return;
  }
  if (env.FILES_BUCKET) {
    await env.FILES_BUCKET.put(`meta/${token}.json`, json, {
      httpMetadata: { contentType: "application/json; charset=utf-8" },
    });
  }
}

async function incrementDownloads(env, token, meta) {
  try {
    const updated = { ...meta, downloads: (meta.downloads || 0) + 1 };
    await saveMeta(env, token, updated);
  } catch (_) {}
}

async function deleteMetaAndFile(env, token) {
  const tasks = [];
  if (env.LINKS_KV) tasks.push(env.LINKS_KV.delete(`meta:${token}`));
  if (env.FILES_BUCKET) {
    tasks.push(env.FILES_BUCKET.delete(`files/${token}`));
    tasks.push(env.FILES_BUCKET.delete(`meta/${token}.json`));
  }
  await Promise.all(tasks);
}

async function resolveMeta(env, token) {
  if (!token) return null;

  // Stateless token (s.<base64url>[.<sig>])
  if (token.startsWith("s.")) {
    const parts = token.split(".");
    const encoded = parts[1] || "";
    const sig = parts[2] || "";
    if (!encoded) return null;

    const secret = (env.UPLOAD_SECRET || "").trim();
    if (secret) {
      const expected = await signStateless(encoded, env);
      if (sig !== expected) return null;
    }

    try {
      const compact = JSON.parse(decodeBase64Url(encoded));
      if (!compact || !isAllowedProxyUrl(compact.u)) return null;
      return {
        token,
        title: String(compact.t || "Shared File"),
        originalFileName: sanitizeFileName(compact.f || "file"),
        category: String(compact.c || "ফাইল"),
        mimeType: String(compact.m || "application/octet-stream"),
        sizeBytes: Math.max(0, Number(compact.s) || 0),
        targetUrl: String(compact.u),
        createdAt: Date.now(),
        expiresAt: compact.e > 0 ? Number(compact.e) : null,
        maxDownloads: compact.x > 0 ? Number(compact.x) : null,
        downloads: 0,
        isExternal: true,
      };
    } catch (_) {
      return null;
    }
  }

  if (env.LINKS_KV) {
    const raw = await env.LINKS_KV.get(`meta:${token}`);
    if (raw) {
      try { return JSON.parse(raw); } catch (_) {}
    }
  }
  if (env.FILES_BUCKET) {
    const obj = await env.FILES_BUCKET.get(`meta/${token}.json`);
    if (obj) {
      try { return await obj.json(); } catch (_) {}
    }
  }
  return null;
}

async function generateUniqueToken(env) {
  for (let i = 0; i < 8; i++) {
    let token = "";
    const bytes = new Uint8Array(6);
    crypto.getRandomValues(bytes);
    for (let j = 0; j < bytes.length; j++) {
      token += TOKEN_CHARS[bytes[j] % TOKEN_CHARS.length];
    }
    const existing = env.LINKS_KV
      ? await env.LINKS_KV.get(`meta:${token}`)
      : env.FILES_BUCKET
      ? await env.FILES_BUCKET.head(`meta/${token}.json`)
      : null;
    if (!existing) return token;
  }
  return crypto.randomUUID().slice(0, 8);
}

async function signStateless(encoded, env) {
  const secret = (env.UPLOAD_SECRET || "").trim();
  if (!secret) return "";
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuf = await crypto.subtle.sign("HMAC", key, enc.encode(encoded));
  const bytes = new Uint8Array(sigBuf);
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "").slice(0, 12);
}

function encodeBase64Url(str) {
  const bytes = new TextEncoder().encode(str);
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function decodeBase64Url(str) {
  let b64 = str.replace(/-/g, "+").replace(/_/g, "/");
  while (b64.length % 4) b64 += "=";
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return new TextDecoder().decode(bytes);
}

function checkAuth(request, env) {
  const secret = (env.UPLOAD_SECRET || "").trim();
  if (!secret) return true;
  const header = request.headers.get("authorization") || "";
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : header.trim();
  return token === secret;
}

function cleanToken(raw) {
  return String(raw || "").replace(/[^a-zA-Z0-9_.\-]/g, "").slice(0, 1800);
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
    .brand-row { display: flex; align-items: center; gap: 12px; margin-bottom: 20px; }
    .avatar {
      width: 46px; height: 46px; border-radius: 50%; object-fit: cover;
      border: 2px solid #00E5FF; box-shadow: 0 0 18px rgba(0, 229, 255, 0.35); flex-shrink: 0;
    }
    .avatar-fallback {
      display: flex; align-items: center; justify-content: center;
      font-family: "Space Grotesk", sans-serif; font-size: 20px; font-weight: 700;
      color: #04101A; background: linear-gradient(135deg, #00E5FF, #6366F1);
    }
    .brand-name { font-family: "Space Grotesk", sans-serif; font-size: 17px; font-weight: 700; color: #F1F5F9; line-height: 1.2; }
    .brand-badge { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; color: #7CF3FF; margin-top: 2px; }
    .live-dot { width: 7px; height: 7px; border-radius: 50%; background: #10B981; box-shadow: 0 0 10px #10B981; animation: pulse 1.8s infinite; }
    @keyframes pulse { 0%, 100% { opacity: 1; transform: scale(1); } 50% { opacity: 0.45; transform: scale(1.25); } }
    .preview-box {
      width: 100%; border-radius: 18px; overflow: hidden; margin-bottom: 18px;
      background: #0F172A; border: 1px solid #243249; max-height: 260px;
      display: flex; align-items: center; justify-content: center;
    }
    .preview-box img, .preview-box video { width: 100%; max-height: 260px; object-fit: cover; display: block; }
    h1 { font-size: 22px; line-height: 1.3; color: #F8FAFC; margin-bottom: 6px; word-break: break-word; }
    .filename { font-family: "JetBrains Mono", monospace; font-size: 12px; color: #94A3B8; margin-bottom: 18px; word-break: break-all; }
    .sub { color: #94A3B8; font-size: 14px; line-height: 1.6; margin-bottom: 20px; }
    .stats-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin-bottom: 20px; }
    .stat { background: #172133; border: 1px solid #243249; border-radius: 14px; padding: 11px 13px; }
    .stat-label { font-size: 11px; color: #94A3B8; margin-bottom: 3px; }
    .stat-value { font-size: 14px; font-weight: 700; color: #F1F5F9; word-break: break-word; }
    .stat-value.cyan { color: #00E5FF; }
    .stat-value.green { color: #6EE7B7; }
    .btn {
      display: flex; align-items: center; justify-content: center; gap: 9px; width: 100%;
      text-decoration: none; background: linear-gradient(135deg, #00E5FF 0%, #0EA5E9 100%);
      color: #04101A; font-weight: 700; font-size: 16px; padding: 15px 20px; border-radius: 16px;
      box-shadow: 0 12px 30px rgba(0, 229, 255, 0.3); transition: transform 0.15s ease;
    }
    .btn:active { transform: scale(0.98); }
    .footer { margin-top: 18px; text-align: center; font-size: 12px; color: #64748B; }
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

function renderDownloadPage(brandName, avatarUrl, meta, origin, isStateless) {
  const mime = String(meta.mimeType || "").toLowerCase();
  const canPreview = !meta.targetUrl || isDirectBinaryHost(meta.targetUrl);
  let previewHtml = "";
  if (canPreview && mime.startsWith("image/")) {
    previewHtml = `<div class="preview-box"><img src="${escapeHtml(origin)}/d/${escapeHtml(meta.token)}?preview=1" alt="${escapeHtml(meta.title)}" /></div>`;
  } else if (canPreview && mime.startsWith("video/")) {
    previewHtml = `<div class="preview-box"><video controls preload="metadata" src="${escapeHtml(origin)}/d/${escapeHtml(meta.token)}?preview=1"></video></div>`;
  }

  const dlStat = isStateless
    ? `<div class="stat"><div class="stat-label">স্ট্যাটাস</div><div class="stat-value green">ডাইরেক্ট চালু</div></div>`
    : `<div class="stat"><div class="stat-label">মোট ডাউনলোড</div><div class="stat-value green">${escapeHtml(meta.maxDownloads ? `${meta.downloads || 0} / ${meta.maxDownloads} বার` : `${meta.downloads || 0} বার`)}</div></div>`;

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
      ${dlStat}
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

function renderHomePage(brandName, avatarUrl, storageMode) {
  const modeLabel =
    storageMode === "r2"
      ? "R2 স্টোরেজ"
      : storageMode === "kv_branded"
      ? "KV ব্র্যান্ডেড"
      : "ব্র্যান্ডেড লিংক";
  return renderShell(
    brandName,
    avatarUrl,
    "হোম",
    `<h1>${escapeHtml(brandName)}</h1>
    <p class="sub">এই সার্ভারটি সরাসরি আপনার বন্ধুদের সাথে ছবি, ভিডিও, APK ও যেকোনো ফাইল নিরাপদে শেয়ার করার জন্য তৈরি। ফাইল ডাউনলোড করতে আপনার পাওয়া লিংকটি খুলুন।</p>
    <div class="stats-grid">
      <div class="stat"><div class="stat-label">স্ট্যাটাস</div><div class="stat-value green">অনলাইন</div></div>
      <div class="stat"><div class="stat-label">মোড</div><div class="stat-value cyan">${escapeHtml(modeLabel)}</div></div>
    </div>`
  );
}
