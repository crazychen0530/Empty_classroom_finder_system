auth.checkAuth();
(() => {
    const date=document.getElementById('date'),room=document.getElementById('roomNumber'),out=document.getElementById('scheduleResults');
    const summary=document.getElementById('scheduleSummary'),button=document.getElementById('scheduleSearch');
    const localDate=value=>new Date(value.getTime()-value.getTimezoneOffset()*60000).toISOString().slice(0,10);
    const clock=value=>{const d=new Date(value);return Number.isNaN(d.getTime())?'时间待确认':d.toLocaleTimeString('zh-CN',{hour:'2-digit',minute:'2-digit',hour12:false});};
    let sequence=0;
    date.value=localDate(new Date());
    async function load(){
        if(!date.value)return;
        const current=++sequence,selected=date.value;
        button.disabled=true;button.textContent='查询中…';out.setAttribute('aria-busy','true');
        out.innerHTML='<div class="loading">正在读取课程安排…</div>';summary.textContent='';
        document.getElementById('scheduleHeading').textContent=new Date(selected+'T12:00:00').toLocaleDateString('zh-CN',{month:'long',day:'numeric',weekday:'long'});
        try{
            const params=new URLSearchParams({date:selected,roomNumber:room.value.trim()});
            const rows=(await api.get('/api/schedule/events?'+params)).data;
            if(current!==sequence)return;
            summary.textContent=rows.length>=2000?'已展示 2000 条，请按教室缩小范围':`${rows.length} 条课程安排`;
            out.innerHTML=rows.length?'<table><thead><tr><th>上课时间</th><th>课程名称</th><th>教室</th><th>授课教师</th></tr></thead><tbody>'+rows.map(r=>`<tr><td class="schedule-date">${uiEscape(clock(r.startTime))} – ${uiEscape(clock(r.endTime))}</td><td><strong>${uiEscape(r.courseName)}</strong></td><td class="schedule-room">${uiEscape(r.roomNumber)}</td><td>${uiEscape(r.teacher||'未填写')}</td></tr>`).join('')+'</tbody></table>':'<div class="empty"><span class="empty-symbol" aria-hidden="true">▦</span><strong>当天没有已导入的课程</strong><p>可以换一个日期或教室号查询。课表可能尚未完善，请结合预约和现场情况判断教室是否可用。</p><a class="btn btn-secondary" href="index.html">返回教室查询</a></div>';
        }catch(e){if(current===sequence){summary.textContent='加载失败';out.innerHTML='<div class="empty error-state"><strong>暂时无法读取课表</strong><p>'+uiEscape(e.message)+'</p><button class="btn btn-secondary" id="retrySchedule">重新加载</button></div>';document.getElementById('retrySchedule').onclick=load;}}
        finally{if(current===sequence){button.disabled=false;button.textContent='查询课表';out.setAttribute('aria-busy','false');}}
    }
    document.getElementById('scheduleForm').onsubmit=e=>{e.preventDefault();load();};
    for(const [id,offset] of [['previousDay',-1],['nextDay',1]])document.getElementById(id).onclick=()=>{const d=date.value?new Date(date.value+'T12:00:00'):new Date();d.setDate(d.getDate()+offset);date.value=localDate(d);load();};
    document.getElementById('today').onclick=()=>{date.value=localDate(new Date());load();};
    load();
})();
