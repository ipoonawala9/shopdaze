import type { MediaKind } from "./types";

/**
 * Console uploads go straight from the browser to Cloudinary on a signed ticket from the API; the API never sees the
 * file, only Cloudinary's signed answer, which it checks before storing anything.
 */

/** A signed slot for posting one file to Cloudinary. `maxBytes` and `kind` come from the API, per file. */
export type UploadTicket = {
  uploadUrl: string; apiKey: string; timestamp: number; folder: string; allowedFormats: string; signature: string;
  maxBytes: number; kind: MediaKind;
};

/** What Cloudinary answered; forwarded to the API, which checks its signature. */
export type UploadedImage = { publicId: string; version: number; format: string; signature: string };

export const MEDIA_ACCEPT = "image/*,video/mp4,video/quicktime,video/webm";

/** How many files upload at once. */
export const PARALLEL_UPLOADS = 3;

export function mediaKindOf(file: File): MediaKind {
  return file.type.startsWith("video/") ? "VIDEO" : "IMAGE";
}

/** 10485760 → "10 MB"; 1024 → "1 KB". */
export function formatBytes(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${Math.round((bytes / (1024 * 1024)) * 10) / 10} MB`;
  if (bytes >= 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${bytes} bytes`;
}

export class UploadFailed extends Error {}

/** The upload was stopped on purpose (the page was left); not something to show. */
export class UploadAborted extends Error {}

/**
 * Posts one file to Cloudinary, reporting progress (0–1). XMLHttpRequest rather than fetch, because only it reports
 * upload progress. No cookies (`withCredentials` false), no CSRF or other extra header: a plain form post. Aborting
 * `signal` cancels the request and rejects with `UploadAborted`.
 */
export function uploadToCloudinary(file: File, ticket: UploadTicket, onProgress?: (fraction: number) => void, signal?: AbortSignal): Promise<UploadedImage> {
  const form = new FormData();
  form.append("file", file);
  form.append("api_key", ticket.apiKey);
  form.append("timestamp", String(ticket.timestamp));
  form.append("folder", ticket.folder);
  form.append("allowed_formats", ticket.allowedFormats);
  form.append("signature", ticket.signature);

  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(new UploadAborted("stopped"));
      return;
    }
    const xhr = new XMLHttpRequest();
    const onAbort = () => xhr.abort();
    signal?.addEventListener("abort", onAbort, { once: true });
    const done = () => signal?.removeEventListener("abort", onAbort);
    xhr.open("POST", ticket.uploadUrl);
    xhr.withCredentials = false;
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && e.total > 0) onProgress?.(e.loaded / e.total);
    };
    xhr.onabort = () => {
      done();
      reject(new UploadAborted("stopped"));
    };
    xhr.onerror = () => {
      done();
      reject(new UploadFailed("the connection dropped"));
    };
    xhr.onload = () => {
      done();
      let data: Record<string, unknown> | null = null;
      try {
        data = JSON.parse(xhr.responseText);
      } catch {
        data = null;
      }
      if (xhr.status >= 200 && xhr.status < 300 && data && typeof data.public_id === "string") {
        onProgress?.(1);
        resolve({ publicId: data.public_id, version: Number(data.version), format: String(data.format), signature: String(data.signature) });
        return;
      }
      const message = (data?.error as { message?: unknown } | undefined)?.message;
      reject(new UploadFailed(typeof message === "string" ? message.toLowerCase() : "the upload was refused"));
    };
    xhr.send(form);
  });
}

/**
 * Runs tasks at most `limit` at a time, across every batch added. A task that throws doesn't stop the others, so each
 * task handles its own errors. After `cancel()` nothing waiting starts and nothing new is accepted.
 */
export function createTaskQueue(limit: number) {
  const waiting: (() => Promise<void>)[] = [];
  let running = 0;
  let cancelled = false;

  function pump() {
    while (!cancelled && running < limit && waiting.length > 0) {
      const task = waiting.shift()!;
      running += 1;
      task()
        .catch(() => {})
        .finally(() => {
          running -= 1;
          pump();
        });
    }
  }

  return {
    add(task: () => Promise<void>) {
      if (cancelled) return;
      waiting.push(task);
      pump();
    },
    cancel() {
      cancelled = true;
      waiting.length = 0;
    },
  };
}
