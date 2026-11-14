let devices=[],editingCamera=null;
const cameraStatus={DISABLED:'已停用',NEVER_SEEN:'等待检测端',STREAMING:'正在取流',CONNECTING:'正在连接',DISCONNECTED:'视频中断',ERROR:'连接失败',STOPPED:'检测端已停止',OFFLINE:'心跳超时'};
const cameraErrors={OPEN_FAILED:'检查视频地址、账号、端口及编码',READ_FAILED:'视频读取中断，正在重连',ONVIF_FAILED:'检查 ONVIF 服务、独立账号、设备时间和 Profile Token',NO_FRAMES:'未收到新画面'};
function showSecret(d){$('deviceSecret').hidden=false;$('deviceSecret').textContent=`摄像头 ID：${d.cameraId}\n设备密钥（仅此次展示，请保存）：${d.token}\n\n在检测端 PowerShell 中设置：\n$env:CAMPUS_CAMERA_TOKEN='${d.token}'\npython vision/worker.py --camera-id ${d.cameraId} --backend ${location.origin}\n\n先检查连接：在上述 python 命令末尾添加 --probe` ;$('deviceSecret').scrollIntoView({block:'center'});}
function resetCameraForm(){editingCamera=null;$('cameraForm').reset();$('room').disabled=false;$('source').required=true;$('sourceHint').textContent='账号密码建议单独填写。支持 USB 索引、RTSP、HTTP MJPEG 或 ONVIF 服务地址。';$('saveCamera').textContent='注册摄像头';$('cancelCameraEdit').hidden=true;$('cameraEditorTitle').textContent='＋ 登记新摄像头';$('cameraEditor').open=false;}
$('cancelCameraEdit').onclick=resetCameraForm;
$('makeCameraUrl').onclick=async()=>{try{const r=await api.post('/api/admin/cameras/template',{vendor:$('cameraVendor').value,host:$('cameraHost').value,port:Number($('cameraPort').value),channel:Number($('cameraChannel').value),stream:Number($('cameraStream').value)});$('source').value=r.data.source;$('cameraMode').value='DIRECT';message('地址已生成，请核对设备端口、通道和码流设置。');}catch(e){message(e.message,'error');}};
$('cameraForm').onsubmit=async e=>{e.preventDefault();$('saveCamera').disabled=true;try{
    const body={name:$('cameraName').value,mode:$('cameraMode').value,username:$('cameraUser').value,profileToken:$('cameraProfile').value,transport:$('cameraTransport').value,openTimeoutMs:Number($('cameraOpenTimeout').value),readTimeoutMs:Number($('cameraReadTimeout').value),clearCredentials:$('clearCameraCredentials').checked};
    if($('source').value.trim())body.source=$('source').value.trim();
    if($('cameraPassword').value||!editingCamera)body.password=$('cameraPassword').value;
    if(editingCamera){await api.put('/api/admin/cameras/'+editingCamera,body);message('配置已保存。Python 检测端会自动重新拉取配置；C++ 检测端请重启。');}
    else {body.roomNumber=$('room').value;showSecret((await api.post('/api/admin/cameras',body)).data);message('设备已注册。在能访问摄像头的电脑上启动检测端。');}
    resetCameraForm();await loadCameras();
}catch(e){message(e.message,'error');}finally{$('saveCamera').disabled=false;}};
function deviceTime(value){if(!value)return '尚无记录';const date=new Date(value);return Number.isNaN(date.getTime())?'尚无记录':date.toLocaleString('zh-CN',{month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit'});}
function renderCameras(){
    $('deviceTotal').textContent=devices.length;
    $('deviceLive').textContent=devices.filter(d=>d.status==='STREAMING').length;
    $('deviceAttention').textContent=devices.filter(d=>!['STREAMING','DISABLED'].includes(d.status)).length;
    const query=$('deviceQuery').value.trim().toLowerCase();
    const rows=devices.filter(d=>`${d.name} ${d.room_number}`.toLowerCase().includes(query));
    $('cameras').innerHTML=rows.length?rows.map(d=>{
        const tone=d.status==='STREAMING'?'badge-good':['ERROR','DISCONNECTED','OFFLINE'].includes(d.status)?'badge-danger':d.status==='DISABLED'?'':'badge-warn';
        return `<article class="device-card"><div class="device-top"><div><h4>${safe(d.name)}</h4><p class="muted">教室 ${safe(d.room_number)} · 设备 #${d.id}</p></div><span class="badge badge-dot ${tone}">${safe(cameraStatus[d.status]||d.status)}</span></div>
        <span class="badge">${d.connection.mode==='ONVIF'?'ONVIF 接入':'直接视频源'}</span><div class="device-source">${safe(d.source_url)}</div>
        ${cameraErrors[d.error_code]?`<p class="device-error">${safe(cameraErrors[d.error_code])}</p>`:''}
        <dl class="device-meta"><div><dt>最近人数上报</dt><dd>${safe(deviceTime(d.last_seen))}</dd></div><div><dt>最近心跳</dt><dd>${safe(deviceTime(d.heartbeat_at))}</dd></div><div><dt>摄像头凭证</dt><dd>${d.connection.hasCredentials?'已安全保存':'未设置'}</dd></div><div><dt>配置版本</dt><dd>v${safe(d.config_version)} · ${safe(d.connection.transport.toUpperCase())}</dd></div></dl>
        <div class="device-actions"><button class="btn btn-secondary btn-sm" data-edit="${d.id}">修改配置</button><button class="btn btn-secondary btn-sm" data-probe="${d.id}">连接检查</button><button class="btn ${d.enabled?'btn-danger':'btn-secondary'} btn-sm" data-toggle="${d.id}">${d.enabled?'停用':'启用'}</button><button class="btn-link" data-rotate="${d.id}">重置密钥</button></div></article>`;
    }).join(''):`<div class="empty"><span class="empty-symbol" aria-hidden="true">◎</span><strong>${devices.length?'没有匹配的设备':'还没有登记摄像头'}</strong><p>${devices.length?'试试其他名称或教室号。':'先登记设备并绑定教室，再到检测机上检查连接。未接入设备时，教室人数会保持未知。'}</p>${devices.length?'':'<button class="btn btn-primary" data-add-camera>登记第一台摄像头</button>'}</div>`;
}
async function loadCameras(){
    $('refreshCameras').disabled=true;
    try{devices=(await api.get('/api/admin/cameras')).data;renderCameras();$('deviceUpdated').textContent='最近刷新 '+new Date().toLocaleTimeString('zh-CN')+' · 每 10 秒自动更新';$('deviceUpdated').className='muted';}
    catch(e){$('deviceUpdated').textContent='状态刷新失败：'+e.message+'。已显示的状态可能过期。';$('deviceUpdated').className='error-state';if(!devices.length)$('cameras').innerHTML='<div class="empty error-state"><strong>设备状态暂不可用</strong><p>请检查服务连接后点击“刷新状态”。</p></div>';throw e;}
    finally{$('refreshCameras').disabled=false;}
}
$('deviceQuery').addEventListener('input',renderCameras);
$('refreshCameras').onclick=()=>loadCameras().catch(e=>message(e.message,'error'));
$('cameras').onclick=async e=>{try{
    const action=e.target.dataset;
    if(e.target.closest('[data-add-camera]')){$('cameraEditor').open=true;$('cameraName').focus();return;}
    if(action.rotate){if(!confirm('重置后旧密钥立即失效，继续？'))return;showSecret((await api.post('/api/admin/cameras/'+action.rotate+'/rotate-token',{})).data);}
    if(action.toggle){const d=devices.find(d=>String(d.id)===action.toggle);await api.put('/api/admin/cameras/'+d.id,{enabled:!d.enabled});message(d.enabled?'已停用；该教室人数将显示为未知。':'已启用，请启动检测端。');}
    if(action.edit){const d=devices.find(d=>String(d.id)===action.edit),c=d.connection;editingCamera=d.id;$('cameraEditor').open=true;$('cameraEditorTitle').textContent='修改设备 · '+d.name;$('cameraName').value=d.name;$('room').value=d.room_number;$('room').disabled=true;$('source').value='';$('source').required=false;$('sourceHint').textContent='现有地址：'+d.source_url+'。留空保留完整地址及隐藏参数。';$('cameraMode').value=c.mode;$('cameraUser').value=c.username;$('cameraPassword').value='';$('cameraProfile').value=c.profileToken;$('cameraTransport').value=c.transport;$('cameraOpenTimeout').value=c.openTimeoutMs;$('cameraReadTimeout').value=c.readTimeoutMs;$('clearCameraCredentials').checked=false;$('saveCamera').textContent='保存配置';$('cancelCameraEdit').hidden=false;$('cameraName').focus();}
    if(action.probe){$('cameraProbe').hidden=false;$('cameraProbe').textContent=`在可访问摄像头的电脑上设置此设备的 CAMPUS_CAMERA_TOKEN，然后运行：\npython vision/worker.py --camera-id ${action.probe} --backend ${location.origin} --probe\n\n成功会输出 PROBE OK 和画面尺寸。本操作不上传画面、不写入人数。`;$('cameraProbe').scrollIntoView({block:'center'});}
    await loadCameras();
}catch(e){message(e.message,'error');}};
Promise.all([loadTerms(),loadBatches(),loadCameras()]).catch(e=>message(e.message,'error'));
setInterval(()=>{if(!document.hidden&&!$('panel-cameras').hidden&&!document.activeElement?.closest('#cameras')&&!$('refreshCameras').disabled)loadCameras().catch(()=>{});},10000);
