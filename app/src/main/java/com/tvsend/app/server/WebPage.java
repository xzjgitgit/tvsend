package com.tvsend.app.server;

/**
 * 浏览器上传页面（与电视端 App 内置，无需额外资源文件）。
 * 参考当贝市场远程推送：扫码后选择文件即自动上传，并展示/管理电视端已上传文件。
 */
public final class WebPage {

    private WebPage() {
    }

    public static String html() {
        return """
                <!doctype html>
                <html lang="zh-CN">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
                <title>TV快传 · 上传到电视</title>
                <style>
                  :root {
                    --bg: #0b1220;
                    --panel: #16213a;
                    --line: #2a3a57;
                    --text: #f4f8ff;
                    --muted: #9cb0cc;
                    --accent: #4cc2ff;
                    --danger: #ff6b6b;
                    --ok: #6ee7b7;
                  }
                  * { box-sizing: border-box; }
                  body {
                    margin: 0;
                    min-height: 100vh;
                    background: radial-gradient(circle at 20% 0%, #1c3358 0%, var(--bg) 55%);
                    color: var(--text);
                    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC",
                                 "Microsoft YaHei", sans-serif;
                    display: flex;
                    flex-direction: column;
                    align-items: center;
                    padding: 32px 18px 48px;
                  }
                  .wrap { width: 100%; max-width: 720px; }
                  header { display: flex; align-items: center; gap: 14px; margin-bottom: 26px; }
                  .logo {
                    width: 52px; height: 52px; border-radius: 16px;
                    background: linear-gradient(135deg, #4cc2ff, #1d78b8);
                    display: grid; place-items: center;
                    font-size: 28px; font-weight: 800; color: #0b1220;
                  }
                  h1 { margin: 0; font-size: 24px; letter-spacing: .5px; }
                  .sub { margin: 4px 0 0; color: var(--muted); font-size: 14px; }
                  .card {
                    background: var(--panel);
                    border: 1px solid var(--line);
                    border-radius: 22px;
                    padding: 28px;
                    box-shadow: 0 18px 60px rgba(0,0,0,.35);
                    margin-bottom: 20px;
                  }
                  .drop {
                    border: 2px dashed #3b5580;
                    border-radius: 18px;
                    padding: 42px 18px;
                    text-align: center;
                    transition: .2s;
                    background: rgba(76,194,255,.04);
                    cursor: pointer;
                  }
                  .drop.over { border-color: var(--accent); background: rgba(76,194,255,.12); }
                  .drop-icon { font-size: 44px; line-height: 1; }
                  .drop-title { margin-top: 14px; font-size: 18px; font-weight: 600; }
                  .drop-desc { margin-top: 8px; color: var(--muted); font-size: 13px; line-height: 1.8; }
                  button {
                    border: 0; border-radius: 12px; padding: 12px 24px;
                    font-size: 15px; font-weight: 600; cursor: pointer;
                    background: var(--accent); color: #06182a;
                  }
                  button:disabled { opacity: .5; cursor: not-allowed; }
                  .bar { height: 8px; border-radius: 99px; background: #243452; margin-top: 22px; overflow: hidden; }
                  .bar > i { display: block; height: 100%; width: 0; border-radius: 99px;
                             background: linear-gradient(90deg, #4cc2ff, #6ee7b7); transition: width .15s; }
                  .tips { margin-top: 14px; color: var(--muted); font-size: 13px; line-height: 1.7; }
                  .msg { margin-top: 10px; min-height: 22px; font-size: 14px; color: var(--muted); }
                  .msg.ok { color: var(--ok); }
                  .msg.err { color: var(--danger); }
                  .section-head { display: flex; align-items: center; justify-content: space-between;
                                  gap: 12px; margin-bottom: 4px; }
                  .section-title { margin: 0; font-size: 17px; font-weight: 600; }
                  .section-sub { margin: 0 0 16px; color: var(--muted); font-size: 13px; }
                  .frow { display: flex; align-items: center; gap: 12px; padding: 14px 0;
                          border-top: 1px solid var(--line); }
                  .frow:first-child { border-top: 0; }
                  .finfo { flex: 1; min-width: 0; }
                  .fname { font-size: 14px; overflow: hidden; text-overflow: ellipsis;
                           white-space: nowrap; }
                  .fmeta { margin-top: 4px; color: var(--muted); font-size: 12px; }
                  button.del { background: transparent; color: var(--danger);
                               border: 1px solid var(--danger); padding: 8px 16px; font-size: 13px; }
                  button.del:hover { background: var(--danger); color: #1a0e12; }
                  button.del-all { background: transparent; color: var(--danger);
                                   border: 1px solid var(--danger); padding: 8px 14px;
                                   font-size: 13px; white-space: nowrap; }
                  button.del-all:hover:not(:disabled) { background: var(--danger); color: #1a0e12; }
                  button.del-all:disabled { opacity: .45; color: var(--muted);
                                            border-color: var(--muted); cursor: not-allowed; }
                  .empty { padding: 22px 0; text-align: center; color: var(--muted); font-size: 14px; }
                  input[type=file] { display: none; }
                  @media (max-width: 480px) {
                    h1 { font-size: 20px; }
                    .card { padding: 20px; }
                    .drop { padding: 32px 12px; }
                  }
                </style>
                </head>
                <body>
                <div class="wrap">
                  <header>
                    <div class="logo">快</div>
                    <div>
                      <h1>TV快传</h1>
                      <p class="sub">选择文件即自动上传到电视</p>
                    </div>
                  </header>

                  <div class="card">
                    <div class="drop" id="drop">
                      <div class="drop-icon">⬆</div>
                      <div class="drop-title">点击选择文件，或拖拽到此处</div>
                      <div class="drop-desc">单文件≤500MB · 总容量≤2GB<br>手机与电视需在同一局域网</div>
                    </div>
                    <input type="file" id="file">
                    <div class="bar"><i id="progress"></i></div>
                    <div class="tips">
                      · 上传过程请勿关闭电视端 TV快传<br>
                      · 若电视提示“未知来源”，请在系统设置中允许 TV快传安装应用
                    </div>
                    <div class="msg" id="msg"></div>
                  </div>

                  <div class="card">
                    <div class="section-head">
                      <h2 class="section-title">已上传文件</h2>
                      <button type="button" class="del-all" id="deleteAllButton">删除所有文件</button>
                    </div>
                    <p class="section-sub">与电视端自动同步，删除会同时移除电视上的文件</p>
                    <div id="fileList"><div class="empty">加载中…</div></div>
                  </div>
                </div>

                <script>
                  const input = document.getElementById('file');
                  const drop = document.getElementById('drop');
                  const progress = document.getElementById('progress');
                  const msg = document.getElementById('msg');
                  const fileList = document.getElementById('fileList');
                  const deleteAllButton = document.getElementById('deleteAllButton');
                  const MAX_FILE = 500 * 1048576;
                  let uploading = false;
                  let lastListKey = null;
                  let lastNames = [];
                  let notice = null;
                  let hasLoaded = false;
                  let loadSeq = 0;

                  function setMsg(text, kind, noticeObj) {
                    msg.textContent = text;
                    msg.className = 'msg' + (kind ? ' ' + kind : '');
                    notice = noticeObj || null;
                  }

                  function fmtSize(n) {
                    if (n < 1048576) return (n / 1024).toFixed(1) + ' KB';
                    if (n < 1073741824) return (n / 1048576).toFixed(1) + ' MB';
                    return (n / 1073741824).toFixed(2) + ' GB';
                  }

                  function fmtTime(ms) {
                    const d = new Date(ms);
                    const p = x => String(x).padStart(2, '0');
                    return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate())
                         + ' ' + p(d.getHours()) + ':' + p(d.getMinutes());
                  }

                  function renderFiles(files) {
                    deleteAllButton.disabled = !files.length;
                    fileList.innerHTML = '';
                    if (!files.length) {
                      const empty = document.createElement('div');
                      empty.className = 'empty';
                      empty.textContent = '暂无已上传文件';
                      fileList.appendChild(empty);
                      return;
                    }
                    files.forEach(f => {
                      const row = document.createElement('div');
                      row.className = 'frow';
                      const info = document.createElement('div');
                      info.className = 'finfo';
                      const name = document.createElement('div');
                      name.className = 'fname';
                      name.textContent = f.name;
                      name.title = f.name;
                      const meta = document.createElement('div');
                      meta.className = 'fmeta';
                      meta.textContent = fmtSize(f.size) + ' · ' + fmtTime(f.time);
                      info.appendChild(name);
                      info.appendChild(meta);
                      const del = document.createElement('button');
                      del.className = 'del';
                      del.type = 'button';
                      del.textContent = '删除';
                      del.onclick = () => removeFile(f.name);
                      row.appendChild(info);
                      row.appendChild(del);
                      fileList.appendChild(row);
                    });
                  }

                  // 列表变化时，同步处理「上传成功」等过时提示，避免电视端删除后仍显示旧文案；
                  // 所有成功/同步类提示统一使用 ok 绿色，与「上传成功」保持一致。
                  function syncNotice(files) {
                    const names = files.map(f => f.name);
                    if (notice && notice.type === 'deletedAll') {
                      notice = null;
                      lastNames = names;
                      return;
                    }
                    const nameSet = new Set(names);
                    const lastSet = new Set(lastNames);
                    const removed = lastNames.filter(n => !nameSet.has(n));
                    const added = names.filter(n => !lastSet.has(n));
                    const renamed = removed.length > 0 && added.length === removed.length;
                    if (notice && notice.type === 'uploaded' && !nameSet.has(notice.name)) {
                      setMsg((renamed ? '电视端已更新「' : '电视端已删除「') + notice.name
                        + '」，列表已同步', 'ok');
                    } else if (notice && notice.type === 'deleted') {
                      notice = null;
                    } else if (removed.length > 0 && !msg.classList.contains('err')) {
                      if (renamed) {
                        setMsg('电视端已更新文件列表', 'ok');
                      } else {
                        const shown = removed.slice(0, 2).join('、');
                        const more = removed.length > 2 ? ' 等 ' + removed.length + ' 个文件' : '';
                        setMsg('电视端已删除「' + shown + '」' + more + '，列表已同步', 'ok');
                      }
                    }
                    lastNames = names;
                  }

                  // 电视端删除/改名/删除所有文件后，页面通过轮询自动同步；
                  // 列表未变化时跳过重绘，避免按钮闪烁或焦点丢失。
                  function loadFiles(force) {
                    const seq = ++loadSeq;
                    fetch('/list', { cache: 'no-store' }).then(r => r.json()).then(data => {
                      if (seq !== loadSeq) return;
                      const files = (data.ok && data.files) ? data.files : [];
                      const key = JSON.stringify(files.map(f => [f.name, f.size, f.time]));
                      if (!force && hasLoaded && key === lastListKey) return;
                      lastListKey = key;
                      hasLoaded = true;
                      renderFiles(files);
                      syncNotice(files);
                    }).catch(() => {
                      if (!hasLoaded) {
                        fileList.innerHTML = '<div class="empty">文件列表加载失败</div>';
                      }
                    });
                  }

                  function removeFile(name) {
                    if (!confirm('确定删除电视上的文件「' + name + '」吗？')) return;
                    fetch('/delete?name=' + encodeURIComponent(name), { method: 'POST' })
                      .then(r => r.json()).then(data => {
                        if (data.ok) {
                          setMsg('已删除 ' + name, 'ok', { type: 'deleted', name: name });
                          loadFiles(true);
                        } else {
                          setMsg('删除失败：' + (data.message || '未知错误'), 'err');
                        }
                      }).catch(() => setMsg('删除失败：网络连接异常', 'err'));
                  }

                  function removeAllFiles() {
                    if (!confirm('确定删除列表中的全部文件吗？此操作不可恢复。')) return;
                    fetch('/delete-all', { method: 'POST' })
                      .then(r => r.json()).then(data => {
                        if (data.ok) {
                          setMsg('已删除所有文件', 'ok', { type: 'deletedAll' });
                          loadFiles(true);
                        } else {
                          setMsg('删除失败：' + (data.message || '未知错误'), 'err');
                        }
                      }).catch(() => setMsg('删除失败：网络连接异常', 'err'));
                  }

                  function upload(file) {
                    if (!file) return;
                    if (file.size > MAX_FILE) {
                      setMsg('文件超过 500MB 限制，请选择更小的文件', 'err');
                      return;
                    }
                    uploading = true;
                    progress.style.width = '0%';
                    setMsg('正在上传 ' + file.name + ' ...');

                    const form = new FormData();
                    form.append('file', file, file.name);
                    const xhr = new XMLHttpRequest();
                    xhr.open('POST', '/upload');
                    xhr.upload.onprogress = e => {
                      if (e.lengthComputable) {
                        progress.style.width = Math.round(e.loaded / e.total * 100) + '%';
                      }
                    };
                    xhr.onload = () => {
                      let data = {};
                      try { data = JSON.parse(xhr.responseText); } catch (e) {}
                      if (xhr.status === 200 && data.ok) {
                        progress.style.width = '100%';
                        const isApk = file.name.toLowerCase().endsWith('.apk');
                        setMsg(isApk
                          ? '上传成功！电视端将自动打开安装器，请在电视上确认安装。'
                          : '上传成功！文件已保存到电视，可在文件列表中查看。', 'ok',
                          { type: 'uploaded', name: file.name });
                        loadFiles(true);
                      } else {
                        setMsg('上传失败：' + (data.message || '服务器返回 ' + xhr.status), 'err');
                      }
                      uploading = false;
                      input.value = '';
                    };
                    xhr.onerror = () => {
                      setMsg('网络连接失败，请确认设备与电视在同一局域网', 'err');
                      uploading = false;
                      input.value = '';
                    };
                    xhr.send(form);
                  }

                  deleteAllButton.onclick = removeAllFiles;
                  drop.onclick = () => { if (!uploading) input.click(); };
                  input.onchange = () => upload(input.files[0]);
                  drop.ondragover = e => { e.preventDefault(); drop.classList.add('over'); };
                  drop.ondragleave = () => drop.classList.remove('over');
                  drop.ondrop = e => {
                    e.preventDefault();
                    drop.classList.remove('over');
                    upload(e.dataTransfer.files[0]);
                  };

                  loadFiles(true);
                  setInterval(() => { if (!document.hidden) loadFiles(false); }, 2000);
                  window.addEventListener('focus', () => loadFiles(false));
                  document.addEventListener('visibilitychange', () => {
                    if (!document.hidden) loadFiles(false);
                  });
                </script>
                </body>
                </html>
                """;
    }
}
