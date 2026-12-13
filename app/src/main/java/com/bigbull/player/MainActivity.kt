package com.bigbull.player

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.*
import androidx.appcompat.app.AppCompatActivity
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    companion object {
        // Akışlara özel Referer / User-Agent başlıklarını tutan önbellek
        val streamHeadersMap = mutableMapOf<String, Map<String, String>>()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Tam ekran ve ekranı açık tutma ayarları
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        )

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F19"))
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = true
                allowContentAccess = true
                allowUniversalAccessFromFileURLs = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                userAgentString = "Mozilla/5.0 (Linux; Android 13; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            }

            // JavaScript ile Kotlin arasında özel başlık (Header) köprüsü
            addJavascriptInterface(HeaderBridge(), "AndroidBridge")

            webChromeClient = WebChromeClient()

            // CORS ve özel Referer/User-Agent başlıklarını yöneten ağ katmanı
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val urlStr = request?.url?.toString() ?: return super.shouldInterceptRequest(view, request)
                    val customHeaders = streamHeadersMap.entries.firstOrNull { urlStr.startsWith(it.key) || urlStr.contains(it.key) }?.value

                    if (customHeaders != null && customHeaders.isNotEmpty()) {
                        return try {
                            val conn = URL(urlStr).openConnection() as HttpURLConnection
                            conn.connectTimeout = 10000
                            conn.readTimeout = 10000
                            customHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                            val mimeType = conn.contentType?.substringBefore(";") ?: "application/vnd.apple.mpegurl"
                            WebResourceResponse(mimeType, "UTF-8", conn.inputStream)
                        } catch (e: Exception) {
                            super.shouldInterceptRequest(view, request)
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }
        }

        setContentView(webView)
        webView.loadDataWithBaseURL("https://katalog.bigbullapp.com/", getEmbeddedPlayerHtml(), "text/html", "UTF-8", null)
    }

    // JS'den gelen stream özel başlıklarını kaydeder
    inner class HeaderBridge {
        @JavascriptInterface
        fun registerStreamHeaders(urlPrefix: String, referer: String, userAgent: String) {
            val map = mutableMapOf<String, String>()
            if (referer.isNotEmpty()) map["Referer"] = referer
            if (userAgent.isNotEmpty()) map["User-Agent"] = userAgent
            if (map.isNotEmpty()) {
                streamHeadersMap[urlPrefix] = map
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    // Tüm Nuvio / Stremio JSON eklentilerini açan gömülü arayüz ve oynatıcı motoru
    private fun getEmbeddedPlayerHtml(): String = """
<!DOCTYPE html>
<html lang="tr">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
  <title>BigBull JSON Player</title>
  <script src="https://cdn.jsdelivr.net/npm/hls.js@latest"></script>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; font-family: 'Segoe UI', Roboto, sans-serif; }
    body { background: #0B0F19; color: #F8FAFC; display: flex; flex-direction: column; height: 100vh; overflow: hidden; }
    
    /* Video Alanı */
    #player-wrap { width: 100%; background: #000; position: relative; aspect-ratio: 16/9; max-height: 44vh; flex-shrink: 0; border-bottom: 1px solid #1E293B; }
    video { width: 100%; height: 100%; object-fit: contain; background: #000; }
    #status { position: absolute; top: 10px; left: 10px; right: 10px; background: rgba(11, 15, 25, 0.85); border: 1px solid #D4AF37; color: #FDE047; padding: 6px 12px; border-radius: 6px; font-size: 12px; pointer-events: none; z-index: 10; }

    /* Üst Kontrol Çubuğu */
    #toolbar { padding: 8px 10px; background: #111827; display: flex; flex-direction: column; gap: 6px; border-bottom: 1px solid #1F2937; }
    .row { display: flex; gap: 6px; width: 100%; }
    select, input, button { padding: 9px 10px; border-radius: 6px; border: 1px solid #374151; background: #1F2937; color: #FFF; font-size: 13px; outline: none; }
    select { flex: 1; }
    input { flex: 2; }
    button { background: #D4AF37; color: #0B0F19; font-weight: bold; border: none; cursor: pointer; padding: 9px 14px; }
    button:active { opacity: 0.8; }

    /* Kategori Sekmeleri */
    #tabs { display: flex; gap: 6px; overflow-x: auto; padding: 6px 10px; background: #0F172A; flex-shrink: 0; }
    .tab { padding: 5px 12px; border-radius: 16px; background: #1E293B; font-size: 12px; white-space: nowrap; cursor: pointer; border: 1px solid transparent; }
    .tab.active { background: #D4AF37; color: #0B0F19; font-weight: bold; }

    /* İçerik Izgarası */
    #grid { flex: 1; overflow-y: auto; padding: 10px; display: grid; grid-template-columns: repeat(auto-fill, minmax(135px, 1fr)); gap: 10px; align-content: start; }
    .card { background: #161E31; border-radius: 8px; padding: 8px; display: flex; flex-direction: column; align-items: center; text-align: center; cursor: pointer; border: 1px solid #1E293B; }
    .card:focus, .card.active { border-color: #D4AF37; background: #1E293B; transform: scale(1.02); }
    .card img { width: 60px; height: 60px; object-fit: contain; border-radius: 6px; margin-bottom: 6px; background: #0B0F19; }
    .card .title { font-size: 12px; font-weight: 600; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
    .card .sub { font-size: 10px; color: #94A3B8; margin-top: 3px; }

    /* Bölüm / Çoklu Kaynak Seçim Modalı */
    #modal { display: none; position: fixed; inset: 0; background: rgba(0,0,0,0.85); z-index: 50; justify-content: center; align-items: center; padding: 16px; }
    #modal-box { background: #1E293B; width: 100%; max-width: 480px; max-height: 80vh; border-radius: 12px; display: flex; flex-direction: column; border: 1px solid #D4AF37; overflow: hidden; }
    #modal-head { padding: 12px 16px; background: #0F172A; display: flex; justify-content: space-between; align-items: center; font-weight: bold; color: #D4AF37; }
    #modal-list { overflow-y: auto; padding: 10px; display: flex; flex-direction: column; gap: 6px; }
    .m-item { padding: 10px; background: #0F172A; border-radius: 6px; cursor: pointer; font-size: 13px; border: 1px solid #334155; }
    .m-item:hover { border-color: #D4AF37; }
  </style>
</head>
<body>

  <div id="player-wrap">
    <div id="status">Hazır</div>
    <video id="video" controls playsinline autoplay></video>
  </div>

  <div id="toolbar">
    <div class="row">
      <select id="preset-url" onchange="document.getElementById('custom-url').value=this.value; loadJsonSource(this.value);">
        <option value="https://katalog.bigbullapp.com/live/manifest.json">BigBull Live (katalog.bigbullapp.com)</option>
        <option value="https://repo.bigbullapp.com/nuvio/manifest.json">BigBull Nuvio Repo (repo.bigbullapp.com)</option>
      </select>
    </div>
    <div class="row">
      <input type="text" id="custom-url" value="https://katalog.bigbullapp.com/live/manifest.json" placeholder="Herhangi bir .json manifest linki yapıştırın...">
      <button onclick="loadJsonSource(document.getElementById('custom-url').value)">AÇ</button>
    </div>
    <div class="row">
      <input type="text" id="search" placeholder="Kanal, dizi veya film ara..." oninput="renderItems()">
    </div>
  </div>

  <div id="tabs"></div>
  <div id="grid"></div>

  <!-- Bölüm / Alternatif Stream Seçici -->
  <div id="modal">
    <div id="modal-box">
      <div id="modal-head">
        <span id="modal-title">Seçim Yapın</span>
        <span style="cursor:pointer;padding:4px 8px;" onclick="closeModal()">✕</span>
      </div>
      <div id="modal-list"></div>
    </div>
  </div>

  <script>
    const video = document.getElementById('video');
    const statusEl = document.getElementById('status');
    const gridEl = document.getElementById('grid');
    const tabsEl = document.getElementById('tabs');
    let allItems = [];
    let categories = ['Tümü'];
    let activeCategory = 'Tümü';
    let hls = null;

    function setStatus(msg) { statusEl.innerText = msg; }

    async function loadJsonSource(url) {
      if (!url) return;
      setStatus('JSON dosyası okunuyor: ' + url);
      allItems = [];
      categories = ['Tümü'];
      activeCategory = 'Tümü';
      gridEl.innerHTML = '';
      tabsEl.innerHTML = '';

      try {
        const res = await fetch(url);
        const data = await res.json();
        const baseUrl = url.replace(/\/manifest\.json.*$/, '');

        // Durum 1: Nuvio Repo (Eklenti listesi dizisi veya addons objesi)
        const addonList = Array.isArray(data) ? data : (data.addons || null);
        if (addonList) {
          setStatus('Repo içindeki eklentiler taranıyor...');
          for (const addon of addonList) {
            const mUrl = addon.transportUrl || addon.manifestUrl || addon.url;
            if (mUrl) await parseSingleManifest(mUrl);
          }
        } 
        // Durum 2: Standart Stremio / Nuvio Manifest.json
        else if (data.catalogs) {
          await parseManifestObject(baseUrl, data);
        } 
        // Durum 3: Doğrudan kanal/stream listesi içeren ham JSON
        else if (data.metas || data.channels || data.streams) {
          const list = data.metas || data.channels || data.streams;
          list.forEach(item => {
            allItems.push({
              id: item.id || item.url || Math.random().toString(),
              name: item.name || item.title || 'İsimsiz',
              type: item.type || 'tv',
              poster: item.poster || item.logo || '',
              directUrl: item.url || '',
              _baseUrl: baseUrl,
              _cat: item.category || item.group || 'Genel'
            });
          });
        }

        buildTabs();
        renderItems();
        setStatus(allItems.length + ' içerik başarıyla yüklendi.');
      } catch (err) {
        console.error(err);
        setStatus('JSON okuma hatası: ' + err.message);
      }
    }

    async function parseSingleManifest(manifestUrl) {
      try {
        const base = manifestUrl.replace(/\/manifest\.json.*$/, '');
        const res = await fetch(manifestUrl);
        const manifest = await res.json();
        await parseManifestObject(base, manifest);
      } catch (e) { console.warn('Alt manifest atlandı:', manifestUrl); }
    }

    async function parseManifestObject(baseUrl, manifest) {
      if (!manifest.catalogs) return;
      for (const cat of manifest.catalogs) {
        try {
          const catName = cat.name || cat.id || cat.type;
          if (!categories.includes(catName)) categories.push(catName);
          const catUrl = `${'$'}{baseUrl}/catalog/${'$'}{cat.type}/${'$'}{cat.id}.json`;
          const res = await fetch(catUrl);
          const catData = await res.json();
          if (catData.metas) {
            catData.metas.forEach(m => {
              allItems.push({ ...m, _baseUrl: baseUrl, _cat: catName });
            });
          }
        } catch (e) { console.warn('Katalog yüklenemedi:', cat.id); }
      }
    }

    function buildTabs() {
      tabsEl.innerHTML = '';
      categories.forEach(cat => {
        const btn = document.createElement('div');
        btn.className = 'tab' + (cat === activeCategory ? ' active' : '');
        btn.innerText = cat;
        btn.onclick = () => { activeCategory = cat; buildTabs(); renderItems(); };
        tabsEl.appendChild(btn);
      });
    }

    function renderItems() {
      const q = document.getElementById('search').value.toLowerCase();
      gridEl.innerHTML = '';
      const filtered = allItems.filter(i => {
        const matchCat = activeCategory === 'Tümü' || i._cat === activeCategory;
        const matchSearch = (i.name || '').toLowerCase().includes(q);
        return matchCat && matchSearch;
      });

      filtered.forEach(item => {
        const card = document.createElement('div');
        card.className = 'card';
        card.tabIndex = 0;
        card.innerHTML = `
          <img src="${'$'}{item.poster || item.logo || ''}" onerror="this.style.opacity='0.2'">
          <div class="title">${'$'}{item.name}</div>
          <div class="sub">${'$'}{item._cat}</div>
        `;
        card.onclick = () => handleItemClick(item);
        gridEl.appendChild(card);
      });
    }

    async function handleItemClick(item) {
      if (item.directUrl) {
        playStreamUrl(item.name, item.directUrl, null);
        return;
      }

      setStatus(item.name + ' kontrol ediliyor...');

      // Eğer Dizi/Seri ise önce bölümleri (/meta/series/...) çek
      if (item.type === 'series') {
        try {
          const metaUrl = `${'$'}{item._baseUrl}/meta/${'$'}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{baseUrl}/catalog/${'$'}{cat.type}/${'$'}{cat.id}.json`;
          const res = await fetch(catUrl);
          const catData = await res.json();
          if (catData.metas) {
            catData.metas.forEach(m => {
              allItems.push({ ...m, _baseUrl: baseUrl, _cat: catName });
            });
          }
        } catch (e) { console.warn('Katalog yüklenemedi:', cat.id); }
      }
    }

    function buildTabs() {
      tabsEl.innerHTML = '';
      categories.forEach(cat => {
        const btn = document.createElement('div');
        btn.className = 'tab' + (cat === activeCategory ? ' active' : '');
        btn.innerText = cat;
        btn.onclick = () => { activeCategory = cat; buildTabs(); renderItems(); };
        tabsEl.appendChild(btn);
      });
    }

    function renderItems() {
      const q = document.getElementById('search').value.toLowerCase();
      gridEl.innerHTML = '';
      const filtered = allItems.filter(i => {
        const matchCat = activeCategory === 'Tümü' || i._cat === activeCategory;
        const matchSearch = (i.name || '').toLowerCase().includes(q);
        return matchCat && matchSearch;
      });

      filtered.forEach(item => {
        const card = document.createElement('div');
        card.className = 'card';
        card.tabIndex = 0;
        card.innerHTML = `
          <img src="${'$'}{item.poster || item.logo || ''}" onerror="this.style.opacity='0.2'">
          <div class="title">${'$'}{item.name}</div>
          <div class="sub">${'$'}{item._cat}</div>
        `;
        card.onclick = () => handleItemClick(item);
        gridEl.appendChild(card);
      });
    }

    async function handleItemClick(item) {
      if (item.directUrl) {
        playStreamUrl(item.name, item.directUrl, null);
        return;
      }

      setStatus(item.name + ' kontrol ediliyor...');

      // Eğer Dizi/Seri ise önce bölümleri (/meta/series/...) çek
      if (item.type === 'series') {
        try {
          const metaUrl = `${'$'}{item._baseUrl}/meta/${'$'}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{cat.type}/${'$'}{cat.id}.json`;
          const res = await fetch(catUrl);
          const catData = await res.json();
          if (catData.metas) {
            catData.metas.forEach(m => {
              allItems.push({ ...m, _baseUrl: baseUrl, _cat: catName });
            });
          }
        } catch (e) { console.warn('Katalog yüklenemedi:', cat.id); }
      }
    }

    function buildTabs() {
      tabsEl.innerHTML = '';
      categories.forEach(cat => {
        const btn = document.createElement('div');
        btn.className = 'tab' + (cat === activeCategory ? ' active' : '');
        btn.innerText = cat;
        btn.onclick = () => { activeCategory = cat; buildTabs(); renderItems(); };
        tabsEl.appendChild(btn);
      });
    }

    function renderItems() {
      const q = document.getElementById('search').value.toLowerCase();
      gridEl.innerHTML = '';
      const filtered = allItems.filter(i => {
        const matchCat = activeCategory === 'Tümü' || i._cat === activeCategory;
        const matchSearch = (i.name || '').toLowerCase().includes(q);
        return matchCat && matchSearch;
      });

      filtered.forEach(item => {
        const card = document.createElement('div');
        card.className = 'card';
        card.tabIndex = 0;
        card.innerHTML = `
          <img src="${'$'}{item.poster || item.logo || ''}" onerror="this.style.opacity='0.2'">
          <div class="title">${'$'}{item.name}</div>
          <div class="sub">${'$'}{item._cat}</div>
        `;
        card.onclick = () => handleItemClick(item);
        gridEl.appendChild(card);
      });
    }

    async function handleItemClick(item) {
      if (item.directUrl) {
        playStreamUrl(item.name, item.directUrl, null);
        return;
      }

      setStatus(item.name + ' kontrol ediliyor...');

      // Eğer Dizi/Seri ise önce bölümleri (/meta/series/...) çek
      if (item.type === 'series') {
        try {
          const metaUrl = `${'$'}{item._baseUrl}/meta/${'$'}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{cat.id}.json`;
          const res = await fetch(catUrl);
          const catData = await res.json();
          if (catData.metas) {
            catData.metas.forEach(m => {
              allItems.push({ ...m, _baseUrl: baseUrl, _cat: catName });
            });
          }
        } catch (e) { console.warn('Katalog yüklenemedi:', cat.id); }
      }
    }

    function buildTabs() {
      tabsEl.innerHTML = '';
      categories.forEach(cat => {
        const btn = document.createElement('div');
        btn.className = 'tab' + (cat === activeCategory ? ' active' : '');
        btn.innerText = cat;
        btn.onclick = () => { activeCategory = cat; buildTabs(); renderItems(); };
        tabsEl.appendChild(btn);
      });
    }

    function renderItems() {
      const q = document.getElementById('search').value.toLowerCase();
      gridEl.innerHTML = '';
      const filtered = allItems.filter(i => {
        const matchCat = activeCategory === 'Tümü' || i._cat === activeCategory;
        const matchSearch = (i.name || '').toLowerCase().includes(q);
        return matchCat && matchSearch;
      });

      filtered.forEach(item => {
        const card = document.createElement('div');
        card.className = 'card';
        card.tabIndex = 0;
        card.innerHTML = `
          <img src="${'$'}{item.poster || item.logo || ''}" onerror="this.style.opacity='0.2'">
          <div class="title">${'$'}{item.name}</div>
          <div class="sub">${'$'}{item._cat}</div>
        `;
        card.onclick = () => handleItemClick(item);
        gridEl.appendChild(card);
      });
    }

    async function handleItemClick(item) {
      if (item.directUrl) {
        playStreamUrl(item.name, item.directUrl, null);
        return;
      }

      setStatus(item.name + ' kontrol ediliyor...');

      // Eğer Dizi/Seri ise önce bölümleri (/meta/series/...) çek
      if (item.type === 'series') {
        try {
          const metaUrl = `${'$'}{item._baseUrl}/meta/${'$'}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{item.poster || item.logo || ''}" onerror="this.style.opacity='0.2'">
          <div class="title">${'$'}{item.name}</div>
          <div class="sub">${'$'}{item._cat}</div>
        `;
        card.onclick = () => handleItemClick(item);
        gridEl.appendChild(card);
      });
    }

    async function handleItemClick(item) {
      if (item.directUrl) {
        playStreamUrl(item.name, item.directUrl, null);
        return;
      }

      setStatus(item.name + ' kontrol ediliyor...');

      // Eğer Dizi/Seri ise önce bölümleri (/meta/series/...) çek
      if (item.type === 'series') {
        try {
          const metaUrl = `${'$'}{item._baseUrl}/meta/${'$'}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{item.name}</div>
          <div class="sub">${'$'}{item._cat}</div>
        `;
        card.onclick = () => handleItemClick(item);
        gridEl.appendChild(card);
      });
    }

    async function handleItemClick(item) {
      if (item.directUrl) {
        playStreamUrl(item.name, item.directUrl, null);
        return;
      }

      setStatus(item.name + ' kontrol ediliyor...');

      // Eğer Dizi/Seri ise önce bölümleri (/meta/series/...) çek
      if (item.type === 'series') {
        try {
          const metaUrl = `${'$'}{item._baseUrl}/meta/${'$'}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{item._cat}</div>
        `;
        card.onclick = () => handleItemClick(item);
        gridEl.appendChild(card);
      });
    }

    async function handleItemClick(item) {
      if (item.directUrl) {
        playStreamUrl(item.name, item.directUrl, null);
        return;
      }

      setStatus(item.name + ' kontrol ediliyor...');

      // Eğer Dizi/Seri ise önce bölümleri (/meta/series/...) çek
      if (item.type === 'series') {
        try {
          const metaUrl = `${'$'}{item._baseUrl}/meta/${'$'}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{item._baseUrl}/meta/${'$'}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{item.type}/${'$'}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{encodeURIComponent(item.id)}.json`;
          const res = await fetch(metaUrl);
          const data = await res.json();
          if (data.meta && data.meta.videos && data.meta.videos.length > 0) {
            showModal(item.name + ' - Bölümler', data.meta.videos.map(v => ({
              label: `S${'$'}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{v.season || 1} B${'$'}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{v.episode || ''} - ${'$'}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{v.title || v.name || 'Bölüm'}`,
              action: () => fetchAndPlayStream(item._baseUrl, 'series', v.id, `${'$'}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{item.name} - ${'$'}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{v.title || ''}`)
            })));
            return;
          }
        } catch (e) { console.warn('Meta verisi bulunamadı, doğrudan stream deneniyor.'); }
      }

      await fetchAndPlayStream(item._baseUrl, item.type, item.id, item.name);
    }

    async function fetchAndPlayStream(baseUrl, type, id, title) {
      setStatus(title + ' akışı alınıyor...');
      try {
        const streamUrl = `${'$'}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{baseUrl}/stream/${'$'}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{type}/${'$'}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{encodeURIComponent(id)}.json`;
        const res = await fetch(streamUrl);
        const data = await res.json();

        if (!data.streams || data.streams.length === 0) {
          setStatus('Yayın kaynağı bulunamadı.');
          return;
        }

        if (data.streams.length === 1) {
          processStreamObj(title, data.streams[0]);
        } else {
          showModal(title + ' - Kaynak Seçin', data.streams.map((s, idx) => ({
            label: s.title || s.name || `Kaynak ${'$'}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
}{idx + 1}`,
            action: () => processStreamObj(title, s)
          })));
        }
      } catch (e) {
        setStatus('Akış alınırken hata oluştu.');
      }
    }

    function processStreamObj(title, streamObj) {
      closeModal();
      const url = streamObj.url;
      if (!url) { setStatus('Geçersiz stream URL.'); return; }

      // Stremio / Nuvio behaviorHints içindeki özel Referer / User-Agent başlıklarını Android'e aktar
      const headers = streamObj.behaviorHints?.proxyHeaders?.request || {};
      const ref = headers['Referer'] || headers['referer'] || '';
      const ua = headers['User-Agent'] || headers['user-agent'] || '';
      if (window.AndroidBridge && (ref || ua)) {
        const prefix = url.substring(0, url.lastIndexOf('/') + 1);
        window.AndroidBridge.registerStreamHeaders(prefix, ref, ua);
      }

      playStreamUrl(title, url);
    }

    function playStreamUrl(title, url) {
      setStatus('Oynatılıyor: ' + title);
      if (hls) { hls.destroy(); hls = null; }

      if (Hls.isSupported() && (url.includes('.m3u8') || !url.match(/\.(mp4|mkv|webm)$/i))) {
        hls = new Hls({ enableWorker: true });
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hls.on(Hls.Events.ERROR, (event, data) => {
          if (data.fatal) {
            video.src = url;
            video.play().catch(() => {});
          }
        });
      } else {
        video.src = url;
        video.play().catch(() => {});
      }
    }

    function showModal(title, options) {
      document.getElementById('modal-title').innerText = title;
      const list = document.getElementById('modal-list');
      list.innerHTML = '';
      options.forEach(opt => {
        const div = document.createElement('div');
        div.className = 'm-item';
        div.innerText = opt.label;
        div.onclick = opt.action;
        list.appendChild(div);
      });
      document.getElementById('modal').style.display = 'flex';
    }

    function closeModal() { document.getElementById('modal').style.display = 'none'; }

    // Başlangıçta varsayılan manifesti yükle
    loadJsonSource(document.getElementById('custom-url').value);
  </script>
</body>
</html>
    """.trimIndent()
}
