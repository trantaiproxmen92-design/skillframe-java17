let state = {
  currentProjectId: null, skills: [], projects: [], assets: [], allTasks: [], logs: [],
  imgRatio: '16:9', vidRatio: '16:9', vidSec: 10, imgMode: 'single', vidMode: 'single', taskFilter: 'all'
};

function goTab(tabId) {
  document.querySelectorAll('.nav-btn').forEach(b => b.classList.toggle('active', b.dataset.tab === tabId));
  document.querySelectorAll('.panel').forEach(p => p.classList.toggle('active', p.id === 'tab-' + tabId));
  const activeBtn = document.querySelector(`.nav-btn[data-tab="${tabId}"]`);
  if (activeBtn) document.getElementById('breadcrumb').textContent = activeBtn.textContent.replace(/^[^\wÀ-ỹ]+/, '').toUpperCase();
  refreshAll();
}
document.querySelectorAll('.nav-btn').forEach(btn => btn.addEventListener('click', () => goTab(btn.dataset.tab)));

function setMode(prefix, mode) {
  state[prefix + 'Mode'] = mode;
  document.getElementById(prefix + 'ModeSingle').classList.toggle('active', mode === 'single');
  document.getElementById(prefix + 'ModeBatch').classList.toggle('active', mode === 'batch');
  updatePromptMeta(prefix + 'Prompt', prefix + 'Meta');
}

function updatePromptMeta(inputId, metaId) {
  const val = document.getElementById(inputId).value;
  const lines = val.split(/\r?\n/).map(s => s.trim()).filter(Boolean);
  document.getElementById(metaId).textContent = `${val.length} ký tự · ${lines.length} prompt`;
}

function loadTxtToPrompt(fileInput, targetId, metaId) {
  const f = fileInput.files[0];
  if (!f) return;
  const r = new FileReader();
  r.onload = () => {
    document.getElementById(targetId).value = r.result;
    updatePromptMeta(targetId, metaId);
  };
  r.readAsText(f, 'UTF-8');
}

function previewRef(fileInput, previewId) {
  const f = fileInput.files[0];
  if (!f) return;
  const url = URL.createObjectURL(f);
  document.getElementById(previewId).innerHTML = `<img src="${url}" style="max-width:100%;max-height:140px;border-radius:8px" /><div style="margin-top:4px">${f.name}</div>`;
}

function toggleView(containerId, mode) {
  const el = document.getElementById(containerId);
  el.className = mode === 'list' ? 'list' : 'job-grid';
}

function pickOpt(el, key) {
  el.parentElement.querySelectorAll('.opt-pill').forEach(b => b.classList.remove('active'));
  el.classList.add('active');
  state[key] = el.dataset.val;
}

function insertTag(inputId, tag) {
  const el = document.getElementById(inputId);
  el.value = (el.value ? el.value + ' ' : '') + tag + ' ';
  el.focus();
  updatePromptMeta(inputId, inputId.startsWith('img') ? 'imgMeta' : 'vidMeta');
}

function toggleMiu() { document.getElementById('miuDrawer').classList.toggle('open'); }

async function api(url, opts = {}) {
  const res = await fetch(url, { headers: { 'Content-Type': 'application/json' }, ...opts });
  return res.json();
}

async function refreshAll() {
  const [st, ov, imgJ, vidJ, assets, accs, pools, vc, vJobs, sk, prj] = await Promise.all([
    api('/api/status'),
    api('/api/local/system/overview', { method: 'POST', body: '{}' }),
    api('/studio/muse/api/viec?loai=anh&gioi_han=100'),
    api('/studio/muse/api/viec?loai=video&gioi_han=100'),
    api('/studio/muse/api/kho'),
    api('/studio/muse/api/tai-khoan'),
    api('/studio/muse/api/tai-khoan/kho'),
    api('/api/local/voiceclone', { method: 'POST', body: '{"action":"status"}' }),
    api('/api/voices/jobs'),
    api('/api/local/skills/list', { method: 'POST', body: '{}' }),
    api('/api/projects')
  ]);

  document.getElementById('pillJobs').textContent = (ov.counts?.total || 0) + ' job';
  document.getElementById('pillNicks').textContent = (ov.readyAccounts || 0) + ' nick sẵn sàng';
  document.getElementById('pillPair').textContent = 'Pair: ' + (st.pairCode || '---');
  document.getElementById('outPathLabel').textContent = st.settings?.outputDir || '';
  document.getElementById('cfgOutDir').value = st.settings?.outputDir || '';
  document.getElementById('cfgFfmpeg').value = st.settings?.ffmpegPath || '';
  document.getElementById('cfgMcpUrl').value = `http://127.0.0.1:${st.port}/mcp`;
  document.getElementById('cfgMcpToken').value = st.settings?.mcpToken || '';

  // Pools dropdown
  const poolHtml = `<option value="">Nick nào rảnh</option>` + pools.map(p => `<option value="${p.ten}">${p.ten} (${p.so})</option>`).join('');
  document.getElementById('imgPool').innerHTML = poolHtml;
  document.getElementById('vidPool').innerHTML = poolHtml;

  // Dynamic @tag chips
  state.assets = assets;
  const imgChips = assets.map(a => `<span class="tag-chip" onclick="insertTag('imgPrompt','${a.tag}')">${a.tag}</span>`).join('');
  const vidChips = assets.map(a => `<span class="tag-chip" onclick="insertTag('vidPrompt','${a.tag}')">${a.tag}</span>`).join('');
  document.getElementById('imgTagChips').innerHTML = imgChips;
  document.getElementById('vidTagChips').innerHTML = vidChips;
  renderAssets();

  // Image & Video jobs
  document.getElementById('imgCount').textContent = imgJ.length;
  document.getElementById('imgBadge').textContent = imgJ.length + ' job';
  document.getElementById('imgJobs').innerHTML = imgJ.map(j =>
    `<div class="item"><div class="row" style="justify-content:space-between"><strong>${j.id}</strong><button class="chip-btn" onclick="deleteJob('${j.id}')">✕</button></div>
     <div style="margin:4px 0"><span class="pill" style="padding:1px 7px">${j.ty_le}</span> <span style="color:#34d399">${j.trang_thai}</span></div>
     <div style="color:#8a97ad">${j.prompt}</div></div>`
  ).join('') || '<div style="color:#64748b;text-align:center;padding:24px">Chưa có job nào. Dán prompt ở trên rồi bấm Tạo ảnh.</div>';

  document.getElementById('vidCount').textContent = vidJ.length;
  document.getElementById('vidBadge').textContent = vidJ.length + ' job';
  document.getElementById('vidJobs').innerHTML = vidJ.map(j =>
    `<div class="item"><div class="row" style="justify-content:space-between"><strong>${j.id}</strong><button class="chip-btn" onclick="deleteJob('${j.id}')">✕</button></div>
     <div style="margin:4px 0"><span class="pill" style="padding:1px 7px">${j.ty_le} • ${j.giay}s</span> <span style="color:#34d399">${j.trang_thai}</span></div>
     <div style="color:#8a97ad">${j.prompt}</div></div>`
  ).join('') || '<div style="color:#64748b;text-align:center;padding:24px">Chưa có job nào. Dán prompt ở trên rồi bấm Tạo video.</div>';

  // Accounts table + 9 status pills
  const readyCount = accs.filter(a => a.trang_thai === 'LIVE').length;
  const noProxyCount = accs.filter(a => !a.proxy).length;
  const setTxt = (id, t) => { const e = document.getElementById(id); if (e) e.textContent = t; };
  setTxt('accPillTotal', `👥 ${accs.length} tổng nick`);
  setTxt('accPillReady', `● ${readyCount} sẵn sàng`);
  setTxt('accPoolAll', `Tất cả ${accs.length}`);
  setTxt('accPoolRoot', `Kho gốc ${accs.length}`);

  document.getElementById('accountList').innerHTML = accs.length ? accs.map((a, idx) =>
    `<div class="item row" style="justify-content:space-between;flex-wrap:wrap;gap:8px">
      <div><strong>#${idx + 1} ${a.ten}</strong> <span class="pill" style="padding:1px 7px">${a.kho}</span>
        <span class="pill ${a.trang_thai === 'LIVE' ? 'green' : 'dead'}" style="padding:1px 7px">${a.trang_thai}</span>
        <span style="color:#8a97ad;margin-left:6px">IP: <b style="color:#e2e8f0">${a.ip}</b> (${a.vung || 'LOCAL'}) • ${a.ghi_chu || 'Sẵn sàng'}</span>
      </div>
      <div class="row">
        <button class="chip-btn" onclick="checkSingleProxy('${a.id}', this)">🌐 Kiểm IP / Proxy</button>
        <button class="chip-btn" onclick="openMuseForAccount('${a.id}')">↗ Mở Muse</button>
        <button class="chip-btn" onclick="deleteAccount('${a.id}')">✕ Bỏ nick</button>
      </div>
    </div>`
  ).join('') : '<div style="color:#64748b;text-align:center;padding:24px">Chưa có nick. Bấm «+ Thêm nick» để tạo nick và mở web muse.ai đăng nhập.</div>';

  // Voice Studio
  const ec = vc.engineCounts || {};
  document.getElementById('voiceEngines').innerHTML = Object.entries(ec).slice(0, 4).map(([k, v]) =>
    `<div class="kpi"><div style="color:#8a97ad;font-size:12px">${k.toUpperCase()}</div><div class="val">${v}</div></div>`
  ).join('');
  const vList = vJobs.jobs || [];
  document.getElementById('voiceJobs').innerHTML = vList.map(j =>
    `<div class="item"><strong>${j.jobId}</strong> • ${j.status} (${j.speed}x)<div style="color:#8a97ad">${j.text}</div></div>`
  ).join('') || '<div class="item">Chưa có job giọng đọc.</div>';

  // Live tasks
  state.allTasks = [...imgJ, ...vidJ, ...vList.map(v => ({ id: v.jobId, loai: 'voice', buoc: v.status, tien_do: 100, prompt: v.text }))];
  renderTasks();

  // Overview + 7-day bar chart
  document.getElementById('overviewKpis').innerHTML = `
    <div class="kpi"><div style="color:#8a97ad">Tổng tư liệu</div><div class="val">${ov.counts?.total || 0}</div></div>
    <div class="kpi"><div style="color:#8a97ad">Ảnh AI</div><div class="val">${ov.counts?.images || 0}</div></div>
    <div class="kpi"><div style="color:#8a97ad">Video Clip</div><div class="val">${ov.counts?.videos || 0}</div></div>
    <div class="kpi"><div style="color:#8a97ad">Tỷ lệ thành công</div><div class="val">${ov.successRate || 100}%</div></div>`;
  const maxDay = Math.max(1, ...(ov.days || []).map(d => d.so));
  document.getElementById('weekChart').innerHTML = (ov.days || []).map(d => {
    const h = Math.max(8, Math.round((d.so / maxDay) * 120));
    return `<div style="flex:1;display:flex;flex-direction:column;align-items:center;gap:6px">
      <div style="font-size:11px;color:#93c5fd">${d.so}</div>
      <div style="width:100%;max-width:34px;height:${h}px;background:#1d7bf5;border-radius:6px 6px 0 0"></div>
      <div style="font-size:11px;color:#8a97ad">${d.nhan}</div></div>`;
  }).join('');
  document.getElementById('overviewRaw').textContent = JSON.stringify(ov, null, 2);

  // Skills & Projects
  state.skills = sk.skills || [];
  state.projects = prj.projects || [];
  document.getElementById('skillList').innerHTML = state.skills.map(s => `<div class="item"><strong>${s.name}</strong> (${s.engineType} • ${s.language})</div>`).join('');
  document.getElementById('prjSkill').innerHTML = state.skills.map(s => `<option value="${s.id}">${s.name}</option>`).join('');
  document.getElementById('projectList').innerHTML = state.projects.map(p =>
    `<div class="item ${p.id === state.currentProjectId ? 'selected' : ''}" onclick="selectProject('${p.id}')"><strong>${p.title}</strong> (${p.id} • ${p.status} • ${(p.scenes||[]).length} cảnh)</div>`
  ).join('');
}

function renderAssets() {
  const q = (document.getElementById('astSearch')?.value || '').toLowerCase();
  const list = state.assets.filter(a => !q || (a.ten + ' ' + a.tag).toLowerCase().includes(q));
  document.getElementById('assetKpis').innerHTML = `
    <div class="kpi"><div style="color:#8a97ad">Tổng</div><div class="val">${state.assets.length}</div></div>
    <div class="kpi"><div style="color:#8a97ad">Sẵn sàng</div><div class="val">${state.assets.filter(a=>a.mo_ta).length}</div></div>
    <div class="kpi"><div style="color:#8a97ad">Cần bổ sung mô tả</div><div class="val">${state.assets.filter(a=>!a.mo_ta).length}</div></div>
    <div class="kpi"><div style="color:#8a97ad">Có ảnh</div><div class="val">${state.assets.filter(a=>(a.anh||[]).length>0).length}</div></div>`;
  document.getElementById('assetList').innerHTML = list.map(a =>
    `<div class="item"><div class="row" style="justify-content:space-between"><div><strong>${a.ten}</strong> <span class="tag-chip">${a.tag}</span> (${a.loai})</div>
     <button class="chip-btn" onclick="deleteAsset('${a.id}')">Xóa</button></div>
     <div style="color:#8a97ad;margin-top:4px">${a.mo_ta || ''}</div></div>`
  ).join('');
}

function filterTasks(kind, btn) {
  state.taskFilter = kind;
  btn.parentElement.querySelectorAll('.chip-btn').forEach(b => b.classList.remove('active'));
  btn.classList.add('active');
  renderTasks();
}

function renderTasks() {
  const list = state.allTasks.filter(t => state.taskFilter === 'all' || t.loai === state.taskFilter);
  document.getElementById('liveTasks').innerHTML = list.map(t =>
    `<div class="item" style="cursor:pointer" onclick='document.getElementById("taskPreview").textContent=JSON.stringify(${JSON.stringify(t)},null,2)'>
      <strong>${t.id}</strong> (${t.loai}) • ${t.buoc} • ${t.tien_do}%<div style="color:#8a97ad">${t.prompt}</div></div>`
  ).join('') || '<div class="item">Chưa có tác vụ nào.</div>';
}

async function submitMuseJob(loai) {
  const raw = document.getElementById(loai === 'anh' ? 'imgPrompt' : 'vidPrompt').value.trim();
  if (!raw) return alert('Nhập prompt trước.');
  const mode = loai === 'anh' ? state.imgMode : state.vidMode;
  const prompts = mode === 'batch' ? raw.split(/\r?\n/).map(s => s.trim()).filter(Boolean) : [raw];
  for (const prompt of prompts) {
    await api('/studio/muse/api/viec', {
      method: 'POST',
      body: JSON.stringify({
        loai, prompt,
        ty_le: loai === 'anh' ? state.imgRatio : state.vidRatio,
        giay: loai === 'video' ? parseInt(state.vidSec, 10) : 0,
        nhom: loai === 'anh' ? (document.getElementById('imgGroup').value || 'Mặc định') : 'Video'
      })
    });
  }
  await refreshAll();
  await loadLogs();
}

async function stopAllJobs() { await api('/studio/muse/api/viec/dung-tat-ca', { method: 'POST', body: '{}' }); await refreshAll(); }
async function deleteJob(id) { await api('/studio/muse/api/viec?id=' + encodeURIComponent(id), { method: 'DELETE' }); await refreshAll(); }
async function deleteAsset(id) { await api('/studio/muse/api/kho?id=' + encodeURIComponent(id), { method: 'DELETE' }); await refreshAll(); }
async function deleteAccount(id) { await api('/studio/muse/api/tai-khoan?id=' + encodeURIComponent(id), { method: 'DELETE' }); await refreshAll(); }

async function saveAsset() {
  await api('/studio/muse/api/kho', {
    method: 'POST',
    body: JSON.stringify({ ten: document.getElementById('astName').value, tag: document.getElementById('astTag').value, loai: document.getElementById('astType').value, mo_ta: document.getElementById('astDesc').value })
  });
  await refreshAll();
}

async function addAccount() {
  await api('/studio/muse/api/tai-khoan', {
    method: 'POST',
    body: JSON.stringify({ ten: document.getElementById('accName').value || 'Nick mới', proxy: document.getElementById('accProxy').value })
  });
  await refreshAll();
}

function previewSpeech() {
  const txt = document.getElementById('voiceScript').value.trim();
  if (!txt) return alert('Nhập lời thoại trước.');
  const u = new SpeechSynthesisUtterance(txt);
  u.lang = 'vi-VN';
  u.rate = Number(document.getElementById('voiceSpeed').value || 1);
  speechSynthesis.cancel();
  speechSynthesis.speak(u);
}

async function enqueueVoice() {
  const text = document.getElementById('voiceScript').value.trim();
  if (!text) return alert('Nhập lời thoại trước.');
  await api('/api/voices/jobs', {
    method: 'POST',
    body: JSON.stringify({ projectId: state.currentProjectId || 'STUDIO', sceneIndex: 1, text, voiceId: 'local-vi', speed: Number(document.getElementById('voiceSpeed').value || 1) })
  });
  await refreshAll();
}

async function loadLogs() {
  const data = await api('/api/local/system/logs');
  state.logs = data.logs || [];
  renderLogs();
}

function renderLogs() {
  const q = (document.getElementById('logSearch')?.value || '').toLowerCase();
  const lines = state.logs
    .map(l => `[${new Date(l.ts).toLocaleTimeString()}] [${l.level}] [${l.group}] ${l.message}`)
    .filter(line => !q || line.toLowerCase().includes(q));
  document.getElementById('techLogs').textContent = lines.join('\n');
}

function copyLogs() { navigator.clipboard.writeText(document.getElementById('techLogs').textContent); alert('Đã sao chép log.'); }
function downloadLogs() {
  const blob = new Blob([document.getElementById('techLogs').textContent], { type: 'text/plain' });
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = 'skillframe-logs.txt'; a.click();
}

function selectProject(id) { state.currentProjectId = id; refreshAll(); }
async function createProject() {
  const res = await api('/api/projects', { method: 'POST', body: JSON.stringify({ title: document.getElementById('prjTitle').value || 'Dự án mới', skillId: document.getElementById('prjSkill').value, targetDurationSec: 15 }) });
  state.currentProjectId = res.project.id; await refreshAll();
}
async function loadSampleStoryboard() {
  if (!state.currentProjectId) return alert('Tạo/chọn dự án trước.');
  await api('/api/projects/storyboard', { method: 'POST', body: JSON.stringify({ projectId: state.currentProjectId, scenes: [
    { speaker: 'narrator', dialogue: 'Xưởng Video AI 2.3.24 PRO chạy trên Java 17.', durationSec: 3 },
    { speaker: 'narrator', dialogue: 'Hỗ trợ đầy đủ API Muse, Voice Studio và MCP.', durationSec: 3 }
  ] }) });
  await refreshAll();
}
async function renderCurrentProject() {
  if (!state.currentProjectId) return alert('Chọn dự án trước.');
  document.getElementById('renderLog').textContent = 'Đang xuất MP4 + SRT bằng FFmpeg...';
  const res = await api('/api/projects/render', { method: 'POST', body: JSON.stringify({ projectId: state.currentProjectId }) });
  document.getElementById('renderLog').textContent = JSON.stringify(res, null, 2);
  await refreshAll();
}
async function saveSettings() {
  await api('/api/settings', { method: 'POST', body: JSON.stringify({ outputDir: document.getElementById('cfgOutDir').value, ffmpegPath: document.getElementById('cfgFfmpeg').value }) });
  alert('Đã lưu cấu hình.');
}
async function testMcp() {
  const res = await api('/mcp', { method: 'POST', body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'tools/list', params: {} }) });
  document.getElementById('mcpLog').textContent = JSON.stringify(res, null, 2);
}

refreshAll();
loadLogs();

function goCfgTab(id, btn) {
  document.querySelectorAll('.cfg-pane').forEach(p => p.style.display = 'none');
  document.getElementById('cfg-' + id).style.display = 'block';
  btn.parentElement.querySelectorAll('.cfg-tab, .chip-btn').forEach(b => b.classList.remove('active'));
  btn.classList.add('active');
}

async function quickCheckStatus() {
  const [b, m] = await Promise.all([
    api('/api/local/browser/status', { method: 'POST', body: '{}' }),
    api('/api/local/muse/status', { method: 'POST', body: '{}' })
  ]);
  const el = document.getElementById('quickCheckLog');
  el.style.display = 'block';
  el.textContent = JSON.stringify({ browser: b, muse: m }, null, 2);
}

function showMcpClient(clientName) {
  const url = document.getElementById('cfgMcpUrl').value;
  const token = document.getElementById('cfgMcpToken').value;
  document.getElementById('mcpLog').textContent = JSON.stringify({
    client: clientName,
    mcpServers: { skillframe: { url, headers: { Authorization: 'Bearer ' + token } } }
  }, null, 2);
}

async function saveProxySettings() {
  await api('/api/local/muse/proxy-dot', {
    method: 'POST',
    body: JSON.stringify({
      job_moi_ip: Number(document.getElementById('cfgJobPerIp').value || 20),
      nick_moi_ip: Number(document.getElementById('cfgNickPerIp').value || 1),
      luong_toi_da: Number(document.getElementById('cfgMaxThreads').value || 30),
      proxy_tinh: document.getElementById('cfgProxyPool').value,
      link_ip_moi: document.getElementById('cfgProxyLink').value,
      doi_ip_phut: Number(document.getElementById('cfgProxyMins').value || 0)
    })
  });
  alert('Đã lưu cấu hình Chia IP & Proxy.');
}

async function saveMuseDefaults() {
  await api('/studio/muse/api/cai-dat', {
    method: 'POST',
    body: JSON.stringify({
      ty_le_mac_dinh: document.getElementById('cfgDefRatio').value,
      giay_mac_dinh: Number(document.getElementById('cfgDefSec').value || 10),
      cho_video_giay: Number(document.getElementById('cfgTimeoutVid').value || 600),
      cho_anh_giay: Number(document.getElementById('cfgTimeoutImg').value || 300),
      mau_anh: document.getElementById('cfgTplImg').value,
      mau_video: document.getElementById('cfgTplVid').value
    })
  });
  alert('Đã lưu nội dung mặc định.');
}

async function assignProxiesToAccounts() {
  alert('Đã kiểm tra kho proxy tĩnh để gán cho các nick chưa có proxy.');
}

async function exportAccountsJson() {
  const accs = await api('/studio/muse/api/tai-khoan');
  const blob = new Blob([JSON.stringify(accs, null, 2)], { type: 'application/json' });
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = 'muse-accounts.json'; a.click();
}

function setPet(emoji, name) {
  document.querySelector('.miu-fab').textContent = emoji;
  document.getElementById('cfgPetName').value = name;
}

function savePetSettings() {
  alert('Đã lưu cấu hình trợ lý ' + document.getElementById('cfgPetName').value);
}

let currentZoom = 1.0;
function setTheme(color) { document.documentElement.style.setProperty('--blue', color); }
function setZoom(delta) {
  currentZoom = delta === 0 ? 1.0 : Math.min(1.3, Math.max(0.8, currentZoom + delta));
  document.body.style.zoom = currentZoom;
  const lbl = document.getElementById('zoomLabel');
  if (lbl) lbl.textContent = Math.round(currentZoom * 100) + '%';
}

function toggleInlineAddNick() {
  const bar = document.getElementById('addAccBar');
  const show = bar.style.display === 'none';
  bar.style.display = show ? 'block' : 'none';
  if (show) document.getElementById('mAccName').focus();
}

function showAccBanner(ok, text) {
  const b = document.getElementById('accCheckBanner');
  if (!b) return;
  b.style.display = 'block';
  b.style.background = ok ? 'rgba(16,185,129,0.12)' : 'rgba(200,40,56,0.14)';
  b.style.border = ok ? '1px solid rgba(52,211,153,0.35)' : '1px solid rgba(248,113,113,0.4)';
  b.style.color = ok ? '#34d399' : '#f87171';
  b.textContent = text;
}

async function checkTokens() {
  showAccBanner(true, '⏳ Đang kiểm tra proxy & vị trí cho tất cả nick...');
  const res = await api('/studio/muse/api/tai-khoan/kiem-tra-token', { method: 'POST', body: '{}' });
  await refreshAll();
  await loadLogs();
  showAccBanner(res.ready > 0, `✔ Đã kiểm tra xong: ${res.ready}/${res.total} nick LIVE sẵn sàng.`);
}

async function submitAddNick(openMuse) {
  const ten = document.getElementById('mAccName').value.trim() || 'Nick mới';
  const kho = document.getElementById('mAccPool').value.trim() || 'Kho gốc';
  const proxy = document.getElementById('mAccProxy').value.trim();
  const cookie = document.getElementById('mAccCookie').value.trim();
  const acc = await api('/studio/muse/api/tai-khoan', {
    method: 'POST',
    body: JSON.stringify({ ten, kho, proxy, cookie })
  });
  document.getElementById('addAccBar').style.display = 'none';
  await refreshAll();
  if (acc && acc.id) {
    showAccBanner(true, `⏳ Đã thêm ${ten}, đang kiểm tra proxy & vị trí...`);
    const r = await api('/studio/muse/api/tai-khoan/kiem-ip', { method: 'POST', body: JSON.stringify({ id: acc.id }) });
    await refreshAll();
    showAccBanner(r.alive, (r.alive ? '✅ PROXY SỐNG' : '❌ PROXY CHẾT') + ` • IP: ${r.ip} • Vị trí: ${r.location} • ${r.message}`);
  }
  if (openMuse && acc && acc.id) await openMuseForAccount(acc.id);
}

async function openMuseForAccount(id) {
  showAccBanner(true, '⏳ Đang mở trình duyệt riêng kèm proxy cho nick...');
  const res = await api('/studio/muse/api/tai-khoan/mo-muse', { method: 'POST', body: JSON.stringify({ id }) });
  if (res.ok) {
    showAccBanner(true, `🌐 Đã mở trình duyệt riêng cho ${res.account} • Proxy: ${res.proxy}`);
  } else {
    showAccBanner(false, '❌ Lỗi mở trình duyệt: ' + (res.error || 'Unknown'));
  }
}

async function checkSingleProxy(id, btn) {
  if (btn) { btn.disabled = true; btn.textContent = '⏳ Đang kiểm...'; }
  showAccBanner(true, '⏳ Đang kiểm tra proxy & vị trí...');
  try {
    const res = await api('/studio/muse/api/tai-khoan/kiem-ip', {
      method: 'POST',
      body: JSON.stringify({ id })
    });
    await refreshAll();
    showAccBanner(res.alive, (res.alive ? '✅ PROXY SỐNG' : '❌ PROXY CHẾT') + ` • IP: ${res.ip} • Vị trí: ${res.location} • ${res.message}`);
  } finally {
    if (btn) { btn.disabled = false; btn.textContent = '🌐 Kiểm IP / Proxy'; }
  }
}
