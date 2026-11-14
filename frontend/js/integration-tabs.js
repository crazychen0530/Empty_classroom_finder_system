(() => {
    const tabs=[...document.querySelectorAll('[role=tab][data-panel]')];
    const select=(name,focus=false)=>{
        if(!tabs.some(t=>t.dataset.panel===name))name='cameras';
        tabs.forEach(tab=>{
            const active=tab.dataset.panel===name;
            tab.setAttribute('aria-selected',String(active));tab.tabIndex=active?0:-1;
            document.getElementById(tab.getAttribute('aria-controls')).hidden=!active;
            if(active&&focus)tab.focus();
        });
    };
    tabs.forEach((tab,index)=>{
        tab.addEventListener('click',()=>{history.replaceState(null,'','#'+tab.dataset.panel);select(tab.dataset.panel);});
        tab.addEventListener('keydown',e=>{
            let next;
            if(e.key==='ArrowRight')next=(index+1)%tabs.length;
            if(e.key==='ArrowLeft')next=(index+tabs.length-1)%tabs.length;
            if(e.key==='Home')next=0;
            if(e.key==='End')next=tabs.length-1;
            if(next===undefined)return;e.preventDefault();tabs[next].click();tabs[next].focus();
        });
    });
    window.addEventListener('hashchange',()=>select(location.hash.slice(1)));
    select(location.hash.slice(1));
})();
