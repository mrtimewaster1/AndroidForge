(function () {
  'use strict';
  if (window.__mageReadDownload) return;
  const create = URL.createObjectURL;
  const revoke = URL.revokeObjectURL;
  const entries = new Map();
  const MAX_ENTRIES = 24;
  const MAX_BYTES = 1024 * 1024 * 1024;
  let bytes = 0;
  function remove(url) {
    const entry = entries.get(url);
    if (!entry) return;
    clearTimeout(entry.timer);
    entries.delete(url);
    bytes -= entry.blob.size;
  }
  URL.createObjectURL = function (object) {
    const url = create.apply(this, arguments);
    if (object instanceof Blob && object.size <= MAX_BYTES) {
      while (entries.size >= MAX_ENTRIES || bytes + object.size > MAX_BYTES) {
        remove(entries.keys().next().value);
      }
      entries.set(url, { blob: object, timer: null });
      bytes += object.size;
    }
    return url;
  };
  URL.revokeObjectURL = function (url) {
    const key = String(url);
    const result = revoke.apply(this, arguments);
    const entry = entries.get(key);
    if (entry && entry.timer === null) entry.timer = setTimeout(() => remove(key), 60000);
    return result;
  };
  function fromData(url) {
    const comma = url.indexOf(',');
    if (comma < 0) throw new Error('Invalid data URL');
    const header = url.slice(5, comma);
    const mime = header.split(';')[0] || 'application/octet-stream';
    const encoded = url.slice(comma + 1);
    const isBase64 = /;base64$/i.test(header);
    if (isBase64) {
      const raw = atob(encoded.includes('%') ? decodeURIComponent(encoded) : encoded);
      const chunks = [];
      for (let i = 0; i < raw.length; i += 131072) {
        const n = Math.min(131072, raw.length - i);
        const part = new Uint8Array(n);
        for (let j = 0; j < n; j++) part[j] = raw.charCodeAt(i + j);
        chunks.push(part);
      }
      return new Blob(chunks, {type: mime});
    }
    const parts = [];
    const encoder = new TextEncoder();
    let raw = '';
    for (let i = 0; i < encoded.length; i++) {
      if (encoded[i] === '%' && /^[0-9a-f]{2}$/i.test(encoded.slice(i+1,i+3))) {
        if (raw) { parts.push(encoder.encode(raw)); raw = ''; }
        parts.push(Uint8Array.of(parseInt(encoded.slice(i+1,i+3),16))); i += 2;
      } else raw += encoded[i];
    }
    if (raw) parts.push(encoder.encode(raw));
    return new Blob(parts, {type: mime});
  }
  async function read(url) {
    if (url.startsWith('data:')) return fromData(url);
    const entry = entries.get(url);
    if (entry) {
      const blob = entry.blob;
      if (entry.timer !== null) remove(url);
      return blob;
    }
    const response = await fetch(url);
    if (!response.ok) throw new Error('Media request failed');
    return response.blob();
  }
  Object.defineProperty(window, '__mageReadDownload', {value: read, configurable: false, writable: false});
})();
