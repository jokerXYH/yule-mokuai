(async function () {
  'use strict';
  const button = document.getElementById('downloadBtn');
  const meta = document.getElementById('versionMeta');
  const notes = document.getElementById('releaseNotes');
  const shaLine = document.getElementById('shaLine');

  function formatMb(bytes) {
    const num = Number(bytes) || 0;
    if (!num) return '未知大小';
    return (Math.round((num / 1024 / 1024) * 10) / 10).toFixed(1) + ' MB';
  }

  try {
    const response = await fetch('version.js?t=' + Date.now(), { cache: 'no-store' });
    if (!response.ok) throw new Error('HTTP ' + response.status);
    let raw = await response.text();
    const start = raw.indexOf('{');
    const end = raw.lastIndexOf('}');
    if (start < 0 || end <= start) throw new Error('清单格式错误');
    const manifest = JSON.parse(raw.slice(start, end + 1));
    if (!manifest.apkUrl || !manifest.versionName) throw new Error('清单字段不完整');

    button.href = manifest.apkUrl;
    button.removeAttribute('aria-disabled');
    button.querySelector('span').textContent = '下载 Android 版 v' + manifest.versionName;
    const codeText = manifest.versionCode ? '（Build ' + manifest.versionCode + '）' : '';
    meta.textContent = formatMb(manifest.size) + ' · v' + manifest.versionName + codeText + ' · Android 7.0+ 直接安装';

    const list = Array.isArray(manifest.releaseNotes) && manifest.releaseNotes.length
      ? manifest.releaseNotes
      : (Array.isArray(manifest.notes) ? manifest.notes : []);
    notes.replaceChildren();
    if (list.length) {
      list.forEach(function (item) {
        if (!item) return;
        const li = document.createElement('li');
        li.textContent = String(item);
        notes.appendChild(li);
      });
    } else {
      const li = document.createElement('li');
      li.textContent = '下载最新版本后可直接覆盖安装，本机战绩与进度将完整保留。';
      notes.appendChild(li);
    }

    if (manifest.sha256) {
      shaLine.textContent = 'SHA-256: ' + String(manifest.sha256).toLowerCase();
    }
  } catch (error) {
    button.querySelector('span').textContent = '暂时无法读取下载地址';
    meta.textContent = '请稍后刷新页面重试';
  }
})();
