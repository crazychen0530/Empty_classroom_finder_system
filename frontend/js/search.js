auth.checkAuth();
const escapeHtml = value => String(value ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
let rooms = [], page = 1, busy = false, allRooms = [], lastFocus, updatedAt = null, lastSearchError=false;
const pageSize = 24;
const results = document.getElementById('results');
const modal = document.getElementById('modal');
const searchForm = document.getElementById('searchForm');
async function search(reset = true) {
    if (busy) return;
    busy = true;
    results.setAttribute('aria-busy','true');
    const button = searchForm.querySelector('button[type=submit]');
    button.disabled = true; button.textContent = '查询中…';
    if (reset) { page = 1; results.innerHTML = '<div class="loading">正在查找教室…</div>'; }
    try {
        const params = new URLSearchParams();
        new FormData(searchForm).forEach((v,k) => { if(v !== '') params.set(k,v); });
        rooms = (await api.get('/api/classrooms/empty?' + params)).data;
        updatedAt = new Date();
        lastSearchError=false;
        page = Math.min(page, Math.max(1, Math.ceil(rooms.length / pageSize)));
        render();
    } catch (error) {
        lastSearchError=true;
        results.innerHTML = '<div class="empty error-state">' + escapeHtml(error.message) + '。请点击查询重试。</div>';
        document.getElementById('pagination').replaceChildren();
        document.getElementById('resultSummary').textContent = '数据加载失败';
        ['metricRooms','metricLive','metricUnknown'].forEach(id=>document.getElementById(id).textContent='—');
    } finally { busy=false; button.disabled=false; button.textContent='查询教室';results.setAttribute('aria-busy','false'); }
}
function render() {
    if(lastSearchError)return;
    const query=document.getElementById('roomQuery').value.trim().toLowerCase();
    const sort=document.getElementById('roomSort').value;
    const visible=rooms.filter(r=>`${r.roomNumber} ${r.building}`.toLowerCase().includes(query)).sort((a,b)=>{
        if(sort==='count'){const difference=(a.currentCount??Infinity)-(b.currentCount??Infinity);if(difference)return difference;}
        if(sort==='capacity'&&a.capacity!==b.capacity)return b.capacity-a.capacity;
        return String(a.roomNumber).localeCompare(String(b.roomNumber),'zh-CN',{numeric:true});
    });
    const fresh = visible.filter(r => r.currentCount != null).length;
    page=Math.min(page,Math.max(1,Math.ceil(visible.length/pageSize)));
    document.getElementById('metricRooms').textContent=visible.length;
    document.getElementById('metricLive').textContent=fresh;
    document.getElementById('metricUnknown').textContent=visible.filter(r=>!r.scheduleKnown).length;
    document.getElementById('resultSummary').textContent = `${visible.length} 间符合条件 · ${updatedAt?.toLocaleTimeString('zh-CN',{hour:'2-digit',minute:'2-digit'})||'—'} 更新`;
    results.innerHTML = visible.length ? visible.slice((page-1)*pageSize, page*pageSize).map(room => {
        const known = room.currentCount != null;
        const ratio = known && room.capacity>0 ? Math.max(0,Math.min(100, room.currentCount / room.capacity * 100)) : 0;
        return `<article class="classroom-card"><div class="classroom-header"><h4>${escapeHtml(room.roomNumber)}</h4><span class="campus-tag">${escapeHtml(room.campus)}</span></div>
        <p class="room-location">${escapeHtml(room.building)} · ${room.floor} 层 · ${room.capacity} 个座位</p>
        <div class="count-line"><strong class="${known?'':'count-unknown'}">${known ? room.currentCount + '<small> 人</small>' : '— <small>待检测</small>'}</strong><span class="badge ${known ? 'badge-good badge-dot' : ''}">${known ? '实时参考人数' : '人数未知'}</span></div>
        <div class="occupancy-track ${known?'':'is-unknown'}" aria-hidden="true"><span style="width:${ratio}%"></span></div>
        <p class="muted count-time">${known ? '最近上报 ' + escapeHtml(new Date(room.countUpdatedAt).toLocaleTimeString('zh-CN')) : '请结合课表和现场情况判断'}</p>
        <span class="badge ${room.scheduleKnown?'badge-good':'badge-warn'}">${room.scheduleKnown ? '当前学期课表已覆盖' : '课表待完善'}</span><div class="classroom-actions"><button class="btn btn-secondary" data-reserve="${room.id}" aria-label="预约 ${escapeHtml(room.roomNumber)} 教室">预约教室 <span aria-hidden="true">↗</span></button></div></article>`;
    }).join('') : '<div class="empty"><span class="empty-symbol" aria-hidden="true">⌕</span><strong>暂时没有匹配的教室</strong><p>试试其他教室号，或放宽校区、容量和占用率条件。</p><button type="button" class="btn btn-secondary" data-reset>清除筛选条件</button></div>';
    document.getElementById('pagination').innerHTML = visible.length > pageSize ? `<button class="btn btn-secondary" id="prevPage" ${page===1?'disabled':''}>上一页</button><span>第 ${page} / ${Math.ceil(visible.length/pageSize)} 页</span><button class="btn btn-secondary" id="nextPage" ${page*pageSize>=visible.length?'disabled':''}>下一页</button>` : '';
    for(const [id,delta] of [['prevPage',-1],['nextPage',1]])document.getElementById(id)?.addEventListener('click',()=>{page+=delta;render();document.querySelector('.results-heading').scrollIntoView({block:'start'});});
}
async function status() {
    const el = document.getElementById('systemStatus');
    try {
        const {data:s} = await api.get('/api/system/status');
        const live = (s.detectors || []).filter(d => Boolean(d.online));
        const healthy=['backend','mysql','redis'].every(k=>s[k]==='UP');
        el.innerHTML = `<span class="service-pill ${healthy?'is-up':'is-down'}"><i aria-hidden="true"></i>${healthy?'查询服务正常':'部分服务异常，数据可能延迟'}</span><span class="service-pill ${live.length?'is-up':'is-wait'}"><i aria-hidden="true"></i>${live.length?'有设备正在上报':'等待摄像头接入'}</span>`+(s.scheduleRules?'':'<span class="service-pill is-wait">课表尚未导入，结果仅供筛选</span>');
    } catch(e) { el.textContent = e.message; }
}
function closeModal(){modal.style.display='none';lastFocus?.focus();}
results.addEventListener('click',e=>{
    if(e.target.closest('[data-reset]')){resetFilters();return;}
    const button=e.target.closest('[data-reserve]'); if(!button)return;
    if(!auth.isLoggedIn()){location.href='login.html';return;}
    const room=rooms.find(r=>String(r.id)===button.dataset.reserve); lastFocus=button;
    const date=new Date(Date.now()-new Date().getTimezoneOffset()*60000).toISOString().slice(0,10);
    document.getElementById('modalBody').innerHTML=`<h3>预约 ${escapeHtml(room.roomNumber)}</h3><p class="muted">提交后等待管理员确认。</p><form id="reserveForm"><div class="form-group"><label for="reserveDate">日期</label><input type="date" id="reserveDate" min="${date}" value="${date}" required></div><div class="form-row"><div class="form-group"><label for="startTime">开始时间</label><input type="time" id="startTime" required></div><div class="form-group"><label for="endTime">结束时间</label><input type="time" id="endTime" required></div></div><div class="form-group"><label for="purpose">用途</label><input id="purpose" maxlength="200" required placeholder="例如：小组学习"></div><p id="reserveMessage" class="form-message" role="alert"></p><button class="btn btn-primary">提交预约</button></form>`;
    modal.style.display='block';document.getElementById('reserveDate').focus();
    document.getElementById('reserveForm').onsubmit=async function(ev){
        ev.preventDefault();const btn=this.querySelector('button');const msg=document.getElementById('reserveMessage');
        const d=document.getElementById('reserveDate').value;
        const start=d+' '+document.getElementById('startTime').value+':00',end=d+' '+document.getElementById('endTime').value+':00';
        if(new Date(start.replace(' ','T'))<=new Date()||end<=start){msg.textContent='请选择未来时间，且结束时间晚于开始时间';return;}
        btn.disabled=true;
        try{await api.post('/api/reservation',{classroomId:room.id,startTime:start,endTime:end,purpose:document.getElementById('purpose').value.trim()});msg.textContent='预约已提交，可在“我的预约”中查看。';btn.textContent='已提交';}
        catch(error){msg.textContent=error.message;btn.disabled=false;}
    };
});
modal.querySelector('.close').onclick=closeModal;
modal.addEventListener('click',e=>{if(e.target===modal)closeModal();});
document.addEventListener('keydown',e=>{
    if(modal.style.display!=='block')return;
    if(e.key==='Escape')closeModal();
    if(e.key==='Tab') { const items=[...modal.querySelectorAll('button:not(:disabled),input')];const first=items[0],last=items[items.length-1];if(e.shiftKey&&document.activeElement===first){e.preventDefault();last.focus();}else if(!e.shiftKey&&document.activeElement===last){e.preventDefault();first.focus();} }
});
searchForm.onsubmit=e=>{e.preventDefault();search();};
function resetFilters(){if(busy)return;searchForm.reset();document.getElementById('roomQuery').value='';document.getElementById('roomSort').value='room';updateBuildings();search();}
document.getElementById('resetFilters').onclick=resetFilters;
document.getElementById('roomQuery').addEventListener('input',()=>{page=1;render();});
document.getElementById('roomSort').addEventListener('change',()=>{page=1;render();});
function updateBuildings(){const campus=document.getElementById('campus').value;const select=document.getElementById('building');select.replaceChildren(new Option('全部教学楼',''));[...new Set(allRooms.filter(r=>!campus||r.campus===campus).map(r=>r.building))].sort((a,b)=>a.localeCompare(b,'zh-CN',{numeric:true})).forEach(v=>select.add(new Option(v,v)));}
document.getElementById('campus').addEventListener('change',updateBuildings);
api.get('/api/classrooms').then(r=>{allRooms=r.data;const campus=document.getElementById('campus');campus.replaceChildren(new Option('全部校区',''));[...new Set(allRooms.map(r=>r.campus))].forEach(v=>campus.add(new Option(v,v)));updateBuildings();}).catch(()=>{});
search();status();
setInterval(()=>{if(!document.hidden&&modal.style.display!=='block'&&!document.activeElement?.closest('#results,#pagination')){search(false);status();}},10000);
