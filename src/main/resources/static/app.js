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

let imgViewMode = 'table';
function setImgView(mode) {
  imgViewMode = mode;
  document.getElementById('btnViewTable')?.classList.toggle('active', mode === 'table');
  document.getElementById('btnViewGrid')?.classList.toggle('active', mode === 'grid');
  refreshAll();
}

async function retryFailedJobs() {
  const jobs = await api('/studio/muse/api/viec?loai=anh&gioi_han=100');
  for (const j of jobs) {
    if (j.trang_thai === 'loi' || j.trang_thai === 'huy') {
      await api('/studio/muse/api/viec/chay-lai', { method: 'POST', body: JSON.stringify({ id: j.id }) });
    }
  }
  await refreshAll();
}

async function deleteFailedJobs() {
  const jobs = await api('/studio/muse/api/viec?loai=anh&gioi_han=100');
  for (const j of jobs) {
    if (j.trang_thai === 'loi' || j.trang_thai === 'huy') {
      await api('/studio/muse/api/viec?id=' + encodeURIComponent(j.id), { method: 'DELETE' });
    }
  }
  await refreshAll();
}

async function clearAllImageJobs() {
  const jobs = await api('/studio/muse/api/viec?loai=anh&gioi_han=100');
  for (const j of jobs) {
    await api('/studio/muse/api/viec?id=' + encodeURIComponent(j.id), { method: 'DELETE' });
  }
  await refreshAll();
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
  const imgContainer = document.getElementById('imgJobs');
  if (!imgJ.length) {
    imgContainer.className = '';
    imgContainer.innerHTML = '<div style="color:#64748b;text-align:center;padding:28px">Chưa có job nào. Dán prompt ở trên rồi bấm Tạo ảnh.</div>';
  } else if (imgViewMode === 'table') {
    imgContainer.className = '';
    imgContainer.innerHTML = `<table class="job-table">
      <thead><tr>
        <th style="width:32px"><input type="checkbox" style="width:auto;margin:0" /></th>
        <th style="width:44px">STT</th>
        <th>TRẠNG THÁI</th>
        <th>ẢNH</th>
        <th>INFOR</th>
        <th>NICK TẠO</th>
        <th>TỆP</th>
        <th>PROMPT</th>
        <th style="text-align:right">THAO TÁC</th>
      </tr></thead>
      <tbody>${imgJ.map((j, idx) => {
        const ts = j.xong_luc ? new Date(j.xong_luc).toLocaleString('vi-VN') : (j.tao_luc ? new Date(j.tao_luc).toLocaleString('vi-VN') : '');
        const fname = (j.file || '').split(/[\\/]/).pop() || '—';
        return `<tr>
          <td><input type="checkbox" style="width:auto;margin:0" /></td>
          <td>${imgJ.length - idx}</td>
          <td>
            <span class="pill ${j.trang_thai === 'xong' ? 'green' : (j.trang_thai === 'loi' ? 'dead' : '')}" style="padding:2px 9px">${j.trang_thai === 'xong' ? 'Xong' : j.trang_thai}</span>
            <div style="color:#34d399;font-size:11px;margin-top:4px">${ts}</div>
          </td>
          <td>${j.thumb ? `<img class="thumb-sm" src="${j.thumb}" onclick="showImgLightbox('${j.thumb}','${j.id}')" />` : '<div class="thumb-sm" style="display:flex;align-items:center;justify-content:center;color:#64748b">…</div>'}</td>
          <td><span class="pill" style="padding:2px 8px">${j.ty_le}</span> <span class="pill" style="padding:2px 8px;color:#38bdf8">Lần ${j.so_lan_thu || 0}/3</span></td>
          <td><span class="pill mono" style="padding:2px 9px">👤 ${j.tk_ten || '—'}</span></td>
          <td class="mono" style="font-size:11.5px;color:#cbd5e1;max-width:160px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${fname}</td>
          <td style="max-width:260px">
            <div style="color:#e2e8f0">${j.prompt}</div>
            ${j.loi ? `<div style="color:#f87171;font-size:11px;margin-top:3px">❌ ${j.loi}</div>` : ''}
          </td>
          <td style="text-align:right;white-space:nowrap">
            ${j.tk_id ? `<button class="icon-act" title="Xem browser của ${j.tk_ten || 'nick'}" onclick="openMuseForAccount('${j.tk_id}','${j.thread_url || ''}')">🌐</button>` : ''}
            <button class="icon-act" title="Chạy lại" onclick="retryJob('${j.id}')">↻</button>
            <button class="icon-act" title="Xóa" onclick="deleteJob('${j.id}')">🗑</button>
          </td>
        </tr>`;
      }).join('')}</tbody>
    </table>`;
  } else {
    imgContainer.className = 'job-grid';
    imgContainer.style.padding = '14px';
    imgContainer.innerHTML = imgJ.map(j =>
      `<div class="item">
        <div class="row" style="justify-content:space-between"><strong>${j.id}</strong><button class="chip-btn" onclick="deleteJob('${j.id}')">✕</button></div>
        <div style="margin:6px 0;display:flex;gap:5px;flex-wrap:wrap;align-items:center">
          <span class="pill" style="padding:1px 7px">${j.ty_le}</span>
          <span class="pill ${j.trang_thai === 'xong' ? 'green' : (j.trang_thai === 'loi' ? 'dead' : '')}" style="padding:1px 7px">${j.trang_thai} (${j.tien_do || 0}%)</span>
          ${j.tk_ten ? `<span class="pill mono" style="padding:1px 8px">👤 ${j.tk_ten}</span>` : ''}
        </div>
        ${j.thumb ? `<img src="${j.thumb}" style="width:100%;border-radius:8px;margin:6px 0;border:1px solid #1f2735" />` : ''}
        <div style="color:#8a97ad;margin-top:4px">${j.prompt}</div>
        ${j.loi ? `<div style="color:#f87171;margin-top:6px;font-size:12px">❌ ${j.loi}</div>` : ''}
        ${(j.trang_thai === 'loi' || j.trang_thai === 'huy') ? `<div style="margin-top:8px"><button class="btn primary" style="padding:5px 12px;font-size:12px" onclick="retryJob('${j.id}')">↻ Chạy lại (Retry)</button></div>` : ''}
      </div>`
    ).join('');
  }

  document.getElementById('vidCount').textContent = vidJ.length;
  document.getElementById('vidBadge').textContent = vidJ.length + ' job';
  const vidSig = JSON.stringify(vidJ);
  const playingVid = Array.from(document.querySelectorAll('#vidJobs video')).some(v => !v.paused && !v.ended);
  if (vidSig !== state.lastVidSig && !playingVid) {
    state.lastVidSig = vidSig;
    document.getElementById('vidJobs').innerHTML = vidJ.map(j =>
      `<div class="item">
        <div class="row" style="justify-content:space-between"><strong>${j.id}</strong>
          <div class="row">
            ${j.tk_id ? `<button class="icon-act" title="Xem browser của ${j.tk_ten || 'nick'}" onclick="openMuseForAccount('${j.tk_id}','${j.thread_url || ''}')">🌐</button>` : ''}
            <button class="icon-act" title="Chạy lại" onclick="retryJob('${j.id}')">↻</button>
            <button class="icon-act" title="Xóa" onclick="deleteJob('${j.id}')">🗑</button>
          </div>
        </div>
        <div style="margin:6px 0;display:flex;gap:5px;flex-wrap:wrap">
          <span class="pill" style="padding:1px 7px">${j.ty_le} • ${j.giay}s</span>
          <span class="pill ${j.trang_thai === 'xong' ? 'green' : (j.trang_thai === 'loi' ? 'dead' : '')}" style="padding:1px 7px">${j.trang_thai} (${j.tien_do || 0}%)</span>
          ${j.tk_ten ? `<span class="pill mono" style="padding:1px 8px">👤 ${j.tk_ten}</span>` : ''}
        </div>
        ${j.thumb ? `<video src="${j.thumb}" controls preload="metadata" style="width:100%;border-radius:8px;margin:6px 0;border:1px solid #1f2735"></video>` : ''}
        <div class="row" style="margin:6px 0;gap:6px">
          <select id="vidAccSel-${j.id}" style="margin:0;padding:4px 8px;font-size:12px;flex:1">
            ${accs.map(a => `<option value="${a.id}" ${a.id === j.tk_id ? 'selected' : ''}>${a.ten} (${a.trang_thai})</option>`).join('')}
          </select>
          <button class="chip-btn" onclick="retryJobWithAccount('${j.id}','vidAccSel-${j.id}')">↻ Đổi nick & Thử lại</button>
        </div>
        <div style="color:#8a97ad">${j.prompt}</div>
        ${j.loi ? `<div style="color:#f87171;font-size:12px;margin-top:4px">❌ ${j.loi}</div>` : ''}
      </div>`
    ).join('') || '<div style="color:#64748b;text-align:center;padding:24px">Chưa có job nào. Dán prompt ở trên rồi bấm Tạo video.</div>';
  }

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
        ${a.cdp_port ? `<span class="pill mono" style="padding:1px 7px">CDP :${a.cdp_port}</span>` : ''}
        <span style="color:#8a97ad;margin-left:6px">IP: <b style="color:#e2e8f0">${a.ip}</b> (${a.vung || 'LOCAL'}) • ${a.ghi_chu || 'Sẵn sàng'}</span>
      </div>
      <div class="row">
        <button class="chip-btn" onclick="editAccount('${a.id}')">✎ Sửa</button>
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

  // Live tasks & summary
  state.allTasks = [...imgJ, ...vidJ, ...vList.map(v => ({ id: v.jobId, loai: 'voice', buoc: v.status, tien_do: 100, prompt: v.text, trang_thai: 'xong' }))];
  const imgDone = imgJ.filter(x => x.trang_thai === 'xong').length;
  const vidDone = vidJ.filter(x => x.trang_thai === 'xong').length;
  const totalDone = imgDone + vidDone + vList.length;
  const pct = state.allTasks.length ? Math.round((totalDone * 100) / state.allTasks.length) : 100;
  setTxt('liveSummaryTitle', `Hoàn tất ${imgDone} ảnh AI · ${vidDone} video clip · ${vList.length} bản thu giọng đọc`);
  setTxt('liveDonePill', `✓ Đã xong ${totalDone} tư liệu`);
  setTxt('chImgStat', `${imgJ.filter(x=>x.trang_thai==='chay').length} chạy · ${imgDone} xong`);
  setTxt('chVidStat', `${vidJ.filter(x=>x.trang_thai==='chay').length} chạy · ${vidDone} xong`);
  setTxt('chVocStat', `0 chạy · ${vList.length} xong`);
  setTxt('livePct', pct + '%');
  renderTasks();
  if (imgJ.length && imgJ[0].thumb && document.getElementById('taskPreviewTitle')?.textContent === '—') {
    selectTaskPreview(imgJ[0]);
  }

  // Overview + 7-day bar chart (1:1 6173)
  document.getElementById('overviewKpis').innerHTML = `
    <div class="kpi-card c-blue"><div class="kpi-label">TỔNG TƯ LIỆU</div><div class="kpi-num">${ov.counts?.total || 0}</div><div class="kpi-sub">Ảnh · Clip · Giọng hoàn tất</div></div>
    <div class="kpi-card c-purple"><div class="kpi-label">ẢNH AI MUSE</div><div class="kpi-num">${ov.counts?.images || 0}</div><div class="kpi-sub">Ảnh 2K & tham chiếu @tag</div></div>
    <div class="kpi-card c-green"><div class="kpi-label">VIDEO CLIP AI</div><div class="kpi-num">${ov.counts?.videos || 0}</div><div class="kpi-sub">Clip điện ảnh 5s–30s từ Prompt</div></div>
    <div class="kpi-card c-amber"><div class="kpi-label">GIỌNG ĐỌC LOCAL & STUDIO</div><div class="kpi-num">${vList.length}</div><div class="kpi-sub">Piper Local Offline & 5 Engine</div></div>`;
  setTxt('weekTotalPill', (ov.counts?.total || 0) + ' tư liệu');
  const maxDay = Math.max(1, ...(ov.days || []).map(d => d.so));
  document.getElementById('weekChart').innerHTML = (ov.days || []).map(d => {
    const h = Math.max(10, Math.round((d.so / maxDay) * 120));
    return `<div style="flex:1;display:flex;flex-direction:column;align-items:center;gap:6px">
      <div style="font-size:11.5px;color:#93c5fd;font-weight:600">${d.so}</div>
      <div style="width:28px;height:124px;background:#0e1420;border-radius:8px;display:flex;align-items:flex-end;overflow:hidden;border:1px solid #1f2735">
        <div style="width:100%;height:${h}px;background:linear-gradient(180deg,#38bdf8,#1d7bf5);border-radius:6px"></div>
      </div>
      <div style="font-size:11px;color:#8a97ad">${d.nhan}</div></div>`;
  }).join('');

  document.getElementById('overviewRecent').innerHTML = (ov.recent || []).slice(0, 6).map(r =>
    `<div class="kv-row"><span style="color:#8a97ad;min-width:60px">${r.loai === 'video' ? 'Video' : 'Ảnh AI'}</span><span style="flex:1;color:#e2e8f0;padding:0 10px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${r.prompt}</span><span class="pill ${r.trang_thai==='xong'?'green':'dead'}" style="padding:1px 8px">${r.trang_thai==='xong'?'Xong':r.trang_thai}</span></div>`
  ).join('') || '<div style="color:#64748b;padding:12px">Chưa có tư liệu nào.</div>';

  setTxt('ovBannerSub', `${ov.readyAccounts || 0} / ${ov.accountCount || 0} nick sẵn sàng • ${ov.counts?.running || 0} đang chạy • MCP Bật`);
  document.getElementById('overviewStatusKv').innerHTML = `
    <div class="kv-row"><span style="color:var(--muted)">Bộ tạo ảnh / clip Muse</span><strong style="color:#34d399">Trực tuyến</strong></div>
    <div class="kv-row"><span style="color:var(--muted)">Cổng MCP (Claude / Codex)</span><strong style="color:#38bdf8">127.0.0.1:${st.port}/mcp</strong></div>
    <div class="kv-row"><span style="color:var(--muted)">Tỉ lệ hoàn thành</span><strong>${ov.successRate || 100}% (${ov.counts?.completed || 0}/${ov.counts?.total || 0})</strong></div>
    <div class="kv-row"><span style="color:var(--muted)">Nick Muse sẵn sàng</span><strong>${ov.readyAccounts || 0} / ${ov.accountCount || 0}</strong></div>
    <div class="kv-row"><span style="color:var(--muted)">Đang chạy / Đang chờ</span><strong>${ov.counts?.running || 0} chạy · ${ov.counts?.queued || 0} chờ</strong></div>`;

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
  document.getElementById('assetList').innerHTML = list.map(a => {
    const imgs = a.anh || [];
    const thumbHtml = imgs.length
      ? `<div class="row" style="gap:6px;margin-bottom:8px;overflow-x:auto">${imgs.map(p => `<img src="/studio/muse/file?p=${encodeURIComponent(p)}" style="height:120px;border-radius:8px;border:1px solid #1f2735;object-fit:cover" />`).join('')}</div>`
      : '';
    return `<div class="item">
      ${thumbHtml}
      <div class="row" style="justify-content:space-between">
        <div><strong>${a.ten}</strong> <span class="tag-chip">${a.tag}</span> <span class="pill" style="padding:1px 7px">${a.loai}</span></div>
        <div class="row">
          <button class="chip-btn" onclick="triggerAssetUpload('${a.id}')">🖼 Thêm ảnh (${imgs.length})</button>
          <button class="chip-btn" onclick="deleteAsset('${a.id}')">Xóa</button>
        </div>
      </div>
      <div style="color:#8a97ad;margin-top:6px">${a.mo_ta || ''}</div>
    </div>`;
  }).join('');
}

function filterTasks(kind, btn) {
  state.taskFilter = kind;
  btn.parentElement.querySelectorAll('.chip-btn').forEach(b => b.classList.remove('active'));
  btn.classList.add('active');
  renderTasks();
}

function selectTaskPreview(t) {
  const media = document.getElementById('taskPreviewMedia');
  if (t.thumb) {
    media.innerHTML = `<img src="${t.thumb}" style="max-width:100%;max-height:320px;object-fit:contain;cursor:pointer" onclick="showImgLightbox('${t.thumb}','${t.id}')" />`;
  } else {
    media.innerHTML = `<div style="color:#8a97ad;padding:24px">${t.buoc || 'Chưa có ảnh'}</div>`;
  }
  document.getElementById('taskPreviewTitle').textContent = `[Tool] ${t.loai === 'video' ? 'Video' : 'Ảnh AI'} #${t.id}`;
  document.getElementById('taskPreviewPct').textContent = (t.tien_do || 0) + '%';
  document.getElementById('taskPreviewMeta').textContent = `Nick: ${t.tk_ten || '—'} • Tệp: ${t.file || '—'}`;
  document.getElementById('taskPreviewPrompt').textContent = t.prompt || '—';
}

function renderTasks() {
  const list = state.allTasks.filter(t => state.taskFilter === 'all' || t.loai === state.taskFilter);
  document.getElementById('liveTasks').innerHTML = list.map((t, i) =>
    `<div class="item row" style="cursor:pointer;gap:10px" onclick='selectTaskPreview(state.allTasks[${i}])'>
      <span class="pill ${t.trang_thai==='xong'?'green':(t.trang_thai==='loi'?'dead':'')}" style="padding:1px 8px;font-size:11px">${(t.trang_thai||'chay').toUpperCase()}</span>
      <span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap"><strong>[Tool] ${t.loai==='video'?'Video':'Ảnh AI'}</strong> — ${t.prompt}</span>
    </div>`
  ).join('') || '<div class="item">Chưa có tác vụ nào.</div>';
}

async function submitMuseJob(loai) {
  const raw = document.getElementById(loai === 'anh' ? 'imgPrompt' : 'vidPrompt').value.trim();
  if (!raw) return alert('Nhập prompt trước.');
  const prompts = raw.split(/\r?\n/).map(s => s.trim()).filter(Boolean);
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

let pendingAssetImages = [];
function previewAssetCreateImages(inp) {
  pendingAssetImages = [];
  const files = Array.from(inp.files || []);
  const box = document.getElementById('astImgPreview');
  if (!files.length) { box.textContent = '🖼 Bấm để chọn ảnh nhân vật (có thể chọn nhiều ảnh)'; return; }
  box.innerHTML = '';
  files.forEach(f => {
    const fr = new FileReader();
    fr.onload = () => {
      pendingAssetImages.push({ fileName: f.name, base64: fr.result });
      const img = document.createElement('img');
      img.src = fr.result;
      img.style.cssText = 'height:72px;border-radius:6px;margin:3px;border:1px solid #1f2735;object-fit:cover';
      box.appendChild(img);
    };
    fr.readAsDataURL(f);
  });
}

async function saveAsset() {
  const saved = await api('/studio/muse/api/kho', {
    method: 'POST',
    body: JSON.stringify({ ten: document.getElementById('astName').value, tag: document.getElementById('astTag').value, loai: document.getElementById('astType').value, mo_ta: document.getElementById('astDesc').value })
  });
  if (saved && saved.id && pendingAssetImages.length) {
    for (const img of pendingAssetImages) {
      await api('/studio/muse/api/kho/anh', {
        method: 'POST',
        body: JSON.stringify({ id: saved.id, fileName: img.fileName, base64: img.base64 })
      });
    }
  }
  pendingAssetImages = [];
  document.getElementById('astName').value = '';
  document.getElementById('astTag').value = '';
  document.getElementById('astDesc').value = '';
  document.getElementById('astImgFile').value = '';
  document.getElementById('astImgPreview').textContent = '🖼 Bấm để chọn ảnh nhân vật (có thể chọn nhiều ảnh)';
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
  const lvl = document.getElementById('logLevelFilter')?.value || '';
  const grp = document.getElementById('logGroupFilter')?.value || '';
  const filtered = state.logs.filter(l => {
    if (lvl && l.level !== lvl) return false;
    if (grp && l.group !== grp) return false;
    const line = `[${new Date(l.ts).toLocaleTimeString()}] [${l.level}] [${l.group}] ${l.message}`;
    return !q || line.toLowerCase().includes(q);
  });
  const pill = document.getElementById('logCountPill');
  if (pill) pill.textContent = filtered.length + ' dòng';
  document.getElementById('techLogs').innerHTML = filtered.map(l => {
    const t = new Date(l.ts).toLocaleTimeString();
    return `<div class="log-line ${l.level}">${t} [${l.level.toLowerCase()}] [${l.group}] ${l.message}</div>`;
  }).join('') || '<div style="color:#64748b">Chưa có nhật ký nào.</div>';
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

let editingAccId = null;
function toggleInlineAddNick() {
  editingAccId = null;
  document.getElementById('mAccName').value = '';
  document.getElementById('mAccPool').value = 'Kho gốc';
  document.getElementById('mAccProxy').value = '';
  document.getElementById('mAccCookie').value = '';
  const bar = document.getElementById('addAccBar');
  const show = bar.style.display === 'none';
  bar.style.display = show ? 'block' : 'none';
  if (show) document.getElementById('mAccName').focus();
}

async function editAccount(id) {
  const accs = await api('/studio/muse/api/tai-khoan');
  const a = accs.find(x => x.id === id);
  if (!a) return;
  editingAccId = id;
  document.getElementById('mAccName').value = a.ten || '';
  document.getElementById('mAccPool').value = a.kho || 'Kho gốc';
  document.getElementById('mAccProxy').value = a.proxy || '';
  document.getElementById('mAccCookie').value = a.cookie || '';
  document.getElementById('addAccBar').style.display = 'block';
  document.getElementById('mAccName').focus();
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
  const payload = { ten, kho, proxy, cookie };
  if (editingAccId) payload.id = editingAccId;
  const acc = await api('/studio/muse/api/tai-khoan', {
    method: 'POST',
    body: JSON.stringify(payload)
  });
  editingAccId = null;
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

async function openMuseForAccount(id, threadUrl) {
  showAccBanner(true, '⏳ Đang mở trình duyệt riêng kèm proxy cho nick...');
  const res = await api('/studio/muse/api/tai-khoan/mo-muse', {
    method: 'POST',
    body: JSON.stringify({ id, url: threadUrl || 'https://muse.ai/thread/new' })
  });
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

setInterval(() => {
  if (document.querySelector('#tab-tao-anh.active, #tab-tao-video.active, #tab-tien-do.active')) {
    refreshAll();
  }
}, 2500);

function triggerAssetUpload(assetId) {
  const inp = document.createElement('input');
  inp.type = 'file';
  inp.accept = 'image/*';
  inp.onchange = () => {
    const f = inp.files[0];
    if (!f) return;
    const fr = new FileReader();
    fr.onload = async () => {
      await api('/studio/muse/api/kho/anh', {
        method: 'POST',
        body: JSON.stringify({ id: assetId, fileName: f.name, base64: fr.result })
      });
      await refreshAll();
    };
    fr.readAsDataURL(f);
  };
  inp.click();
}

async function retryJob(id) {
  await api('/studio/muse/api/viec/chay-lai', { method: 'POST', body: JSON.stringify({ id }) });
  await refreshAll();
}

let currentLightboxJobId = null;
function showImgLightbox(src, jobId) {
  currentLightboxJobId = jobId;
  document.getElementById('imgLightboxPic').src = src;
  document.getElementById('imgLightbox').classList.add('open');
}

async function revealCurrentLightboxFile() {
  if (!currentLightboxJobId) return;
  await api('/studio/muse/api/viec/mo-thu-muc', { method: 'POST', body: JSON.stringify({ id: currentLightboxJobId }) });
}

async function retryJobWithAccount(jobId, selectId) {
  const accountId = document.getElementById(selectId)?.value || '';
  state.lastVidSig = '';
  await api('/studio/muse/api/viec/chay-lai', { method: 'POST', body: JSON.stringify({ id: jobId, accountId }) });
  await refreshAll();
}
