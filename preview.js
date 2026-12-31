// A self-contained, in-memory sample day. No account, microphone or calendar access.
(() => {
  "use strict";
  const dialog = document.querySelector("#try-app");
  if (!dialog.showModal) return;
  const launch = document.querySelector("#launch");
  const display = dialog.querySelector(".display");
  const handset = dialog.querySelector(".handset");
  const sim = document.querySelector("#sim");
  const theme = dialog.querySelector("#appearance");
  const models = [...dialog.querySelectorAll("[data-phone]")];
  const sky = document.querySelector(".sky");
  const reduceMotion = matchMedia("(prefers-reduced-motion: reduce)");
  const recording = document.querySelector("#recording");
  const narrator = new Audio();
  narrator.preload = "none";
  narrator.src = recording.src;

  const shapes = {
    today: '<circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="3"/><path d="M12 1v3m0 16v3M1 12h3m16 0h3"/>',
    plan: '<rect x="4" y="3" width="16" height="18" rx="4"/><path d="m7 9 1 1 2-3m2 2h5M7 15l1 1 2-3m2 2h5"/>',
    you: '<circle cx="12" cy="8" r="4"/><path d="M4 21a8 7 0 0 1 16 0"/>',
    plus: '<path d="M12 3v18M3 12h18"/>',
    habit: '<path d="M1 12h5l3-8 5.5 16 3-8H23"/>',
    calendar: '<rect x="3" y="5" width="18" height="16" rx="3"/><path d="M8 2v6m8-6v6M3 11h18m-12 4h.1m4 0h.1m4 0h.1"/>',
    task: '<path d="M19 13v5a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h9m-7 7 4 4L22 4"/>',
    important: '<path d="m12 2 3 6.4 7 .9-5 5 1.2 7-6.2-3.4-6.2 3.4 1.2-7-5-5 7-.9Z"/>',
    meeting: '<circle cx="9" cy="8" r="3.8"/><path d="M2 20a7 6 0 0 1 14 0m0-16q6 4 0 8m2 2q4 1 4 6"/>',
    down: '<path d="m6 9 6 6 6-6"/>',
    search: '<circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/>'
  };
  const icon = name => '<svg viewBox="0 0 24 24" aria-hidden="true">' +
    (shapes[name] || '<use href="#' + name + '"/>') + '</svg>';
  const escape = text => String(text).replace(/[&<>"']/g, c =>
    ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"})[c]);
  const button = (action, content, css="", attrs="") =>
    `<button type="button" class="${css}" data-action="${action}" ${attrs}>${content}</button>`;
  const tap = (action, image, label, css="") =>
    button(action,icon(image),"tap " + css,`aria-label="${label}"`);
  const simpleRow = (action, image, label, value="") =>
    button(action,`<span>${icon(image)}${label}</span><small>${value}</small>${icon("next")}`,"sim-link");
  const say = text => { document.querySelector("#demo-message").textContent = text; };
  const kinds = {task:"Task",event:"Event",habit:"Habit",meeting:"Meeting"};
  const days = ["Today","Tomorrow"];
  const date = new Date();
  const format = (options,offset=0) => new Date(date.getFullYear(),date.getMonth(),date.getDate()+offset)
    .toLocaleDateString("en-US",options);
  const stamp = time => {
    if (!time) return "";
    const [h,m] = time.split(":");
    return (h % 12 || 12) + ":" + m + (h < 12 ? " AM" : " PM");
  };
  const initial = () => [
    {id:1,kind:"task",name:"Finish the presentation",time:"10:00",day:0,star:true},
    {id:2,kind:"task",name:"Pick up flowers",time:"16:30",day:0},
    {id:3,kind:"meeting",name:"Design review",time:"11:30",day:0},
    {id:4,kind:"event",name:"Lunch with Maya",time:"13:00",day:0},
    {id:5,kind:"habit",name:"Read for 20 minutes",day:0,done:true},
    {id:6,kind:"habit",name:"Go for a walk",day:0}
  ];
  let items, nextId, page, expanded, overlay, lastId, draft, undoTimer, dismissTimer;
  const habits = () => items.filter(i=>i.kind==="habit");
  const done = list => list.filter(i=>i.done).length;
  const count = list => done(list) + " of " + list.length;
  const byTime = (a,b) => a.day - b.day || (a.time || "25").localeCompare(b.time || "25");
  const today = () => items.filter(i=>!i.day);
  const pending = () => today().filter(i=>i.kind==="task" && !i.done).sort(byTime);
  function reset() {
    items = initial();
    nextId = 7;
    page = "today";
    expanded = overlay = lastId = draft = null;
    setTheme(false);
    render();
  }
  function note(message, previous) {
    clearTimeout(undoTimer);
    sim.querySelector(".notice")?.remove();
    const bar = document.createElement("div");
    bar.className = "notice";
    bar.textContent = message;
    const undo = document.createElement("button");
    undo.textContent = "Undo";
    undo.onclick = () => {
      items = previous;
      render(true);
      say("Change undone");
    };
    bar.appendChild(undo);
    sim.appendChild(bar);
    say(message + ". Undo available.");
    undoTimer = setTimeout(()=>{ if(!bar.matches(":focus-within")) bar.remove(); },4600);
  }
  function update(change, message, preserve=false) {
    const previous = items.map(item=>({...item}));
    change();
    overlay = null;
    render(preserve);
    note(message, previous);
  }
  function row(item) {
    const {id,name,kind,star,day,time} = item;
    const checked = !!item.done;
    const mark = ["habit","task"].includes(kind) ?
      button("tick",checked?icon("check"):"","sim-tick",
        `aria-pressed="${checked}" aria-label="${checked?"Reopen":"Complete"} ${escape(name)}"`) : icon(kind==="event"?"calendar":kind);
    const sub = [day?"Tomorrow":"",stamp(time)].filter(Boolean).join(" · ");
    return `<div class="sim-item ${checked?"finished":""}" data-id="${id}">${mark}
      ${button("edit",escape(name)+(sub?"<br><small>"+sub+"</small>":""),"label")}
      ${kind==="habit"?"":button("star",icon("important"),"star",`aria-label="Important, ${escape(name)}" aria-pressed="${!!star}"`)}
    </div>`;
  }
  const reviewCard = () => button("review",'<span><strong>Morning review</strong><small>With Aura · Sample</small></span>'+icon("play"),"sim-review");
  const call = () => button("aura",'<i class="pearl"></i>Call Aura',"pill");
  const nav = () => '<div class="sim-nav" role="group" aria-label="Demo navigation">' +
    ["Today","Plan","You"].map(label=>button("page",icon(label.toLowerCase())+label,"",
      `data-to="${label.toLowerCase()}" ${page===label.toLowerCase()?'aria-current="page"':""}`)).join("") +
    tap("add","plus","Add to your day","primary")+tap("voice","mic","Try voice planner")+"</div>";
  function todayScreen() {
    const task = pending()[0];
    const focus = task ? `<div class="focus-card" data-id="${task.id}">
      ${button("edit",escape(task.name),"focus-title")}
      <p>One step at a time.</p>
      <div class="flex">${button("tick",icon("check")+"Done","pill primary")}${button("edit",task.time?"Set for "+stamp(task.time):"Find a time","pill")}</div>
    </div>` : `<div class="focus-card"><h4>All caught up.</h4><p>Your tasks for today are done.</p>
      ${button("add",icon("plus")+"New task","pill primary")}</div>`;
    const next = today().filter(i=>["event","meeting"].includes(i.kind) && (i.time||"24") >= "09:41").sort(byTime)[0];
    return `<div class="sim-header"><div class="flex today-date"><strong>${String(date.getDate()).padStart(2,"0")}</strong><i></i>
      <small>${format({weekday:"short"})}<br>${format({month:"short"})} ’${format({year:"2-digit"})}</small></div>${call()}</div>
      <p>Good morning</p>
      <div class="timeline">9:41 AM<i></i>Now</div>
      ${focus}${reviewCard()}${simpleRow("habits","habit","Habits",count(habits()))}
      ${next?`<div data-id="${next.id}">${simpleRow("edit","calendar",escape(next.name),stamp(next.time))}</div>`:""}`;
  }
  function group(key,label,symbol,color,subset) {
    const open = expanded===key;
    const head = `<span><i style="display:flex;color:${color}">${icon(symbol)}</i>${label}</span>
       <small>${subset.length || ""}</small>${icon("down")}`;
    let details="";
    if (open) {
      const rows = subset.slice().sort(byTime).map(row).join("");
      const empty = key==="important"?"Tap the star beside a task or event to see it here.":"Nothing here yet.";
      const type = key==="calendar"?"event":key==="important"?"task":key;
      const action = key==="aura"? call()+reviewCard() :
        (rows || "<p>"+empty+"</p>")+button("add",icon("plus")+"Add "+kinds[type].toLowerCase(),"pill secondary",'data-kind="'+type+'"');
      details = '<div class="sublist">'+action+'</div>';
    }
    return `<div class="group">${button("expand",head,"sim-link",`data-group="${key}" aria-expanded="${open}"`)}${details}</div>`;
  }
  function planScreen() {
    return `<div class="sim-header"><div><h3>Plan</h3><small>${format({weekday:"long",day:"numeric",month:"short"})}</small></div>${tap("search","search","Search plan")}</div>`+
      group("important","Important","important","#c16b39",items.filter(i=>i.star))+
      group("task","To-do","task","#647edb",items.filter(i=>i.kind==="task"))+
      group("calendar","Calendar","calendar","#aa74c5",items.filter(i=>i.kind!=="habit"))+
      group("habit","Habits","habit","#419287",habits())+
      group("meeting","Meetings","meeting","#4b90b6",items.filter(i=>i.kind==="meeting"))+
      group("aura","Aura","wave","var(--accent)",[]);
  }
  function youScreen() {
    const total = done(today());
    const week = Array.from({length:7},(_,index)=>{
      const offset = index - 6;
      return `<span>${format({weekday:"narrow"},offset)}<b class="${!offset && total?"checked":""}">${format({day:"numeric"},offset)}</b></span>`;
    }).join("");
    return `<div class="sim-header"><div class="flex"><i class="letter">A</i><div><h4>Your profile</h4><small>Demo day</small></div></div>
     ${tap("theme",display.hasAttribute("data-dark")?"day":"moon","Switch theme")}</div>
     <div class="cap">This week <small>${total} done</small></div>
     <div class="week">${week}</div>
     <div class="cap">Today · ${total} done</div>
     <div class="panel"><b>${count(habits())} habits</b><p>${count(today().filter(i=>i.kind==="task"))} tasks completed</p></div>
     ${simpleRow("review","wave","Morning review")}${simpleRow("habits","habit","My habits")}
     ${today().filter(i=>i.done).map(row).join("")}`;
  }
  function sheet(title, content) {
    return `<section class="sheet" aria-label="${title}"><div class="sim-header"><h4>${title}</h4>
      ${tap("back","exit","Close panel")}</div>${content}</section>`;
  }
  function editor() {
    const {id,kind,name,time,day} = draft;
    const habit = kind==="habit";
    const choice = id ? "" : '<div class="opts">'+Object.entries(kinds).map(([key,label])=>
      button("kind",label,"",`data-kind="${key}" aria-pressed="${key===kind}"`)).join("")+"</div>";
    return sheet(id?"Edit "+kinds[kind].toLowerCase():"Add to your day",
      choice+`<form id="entry">
      <label>${habit?"Habit name":"Title"}<input name="name" value="${escape(name)}" required maxlength="70" autocomplete="off"
       placeholder="${habit?"Read after breakfast":"Call the studio"}"></label>
      ${habit?"<p>Check in once each day.</p>":`<div class="opts">${days.map((label,index)=>button("date",label,"",
        `data-day="${index}" aria-pressed="${day===index}"`)).join("")}</div>
      <label>Start time<input type="time" name="time" value="${time||""}"></label>`}
      <button class="pill primary" type="submit">${habit?"Save habit":"Save"}</button></form>`+
      (id?button("delete","Delete "+kinds[kind].toLowerCase(),"pill negative"):""));
  }
  function matches(query) {
    return items.filter(item=>item.name.toLowerCase().includes(query.trim().toLowerCase())).sort(byTime)
      .map(row).join("")||"<p>No matches in this plan.</p>";
  }
  function auraScreen() {
    const task = pending()[0];
    const target = task ? "“"+escape(task.name)+"”" : "";
    const proposal = overlay==="move";
    const review = overlay==="review";
    const text = review ? `You’ve finished ${count(today().filter(i=>i.kind==="task"))} tasks and checked off ${count(habits())} habits.
      ${task?"Up next is "+target+(task.time?" at "+stamp(task.time):"")+".":"Your task list is clear."}` :
      proposal ? "Move "+target+" to tomorrow at 9:00 AM?" :
      task ? "Let’s start with "+target+". Would tomorrow morning work better?" : "Your tasks for today are done. Shall we add one for tomorrow?";
    const actions = proposal ?
      button("confirm","Confirm move","pill primary")+button("aura","Cancel","pill secondary") :
      (task?button("move","Move that to tomorrow at nine","pill primary"):button("tomorrow","Plan tomorrow","pill primary"))+
      button(review?"aura":"review",review?"Call Aura":"Read review","pill secondary");
    return `<section class="sheet review-pane">
      <div class="sim-header"><h4>${review?"Morning review":"Aura"}</h4>${tap("back","exit","End preview")}</div>
      <small>${review?format({weekday:"long",month:"long",day:"numeric"}):"Guided demo · Morning clarity"}</small>
      <button class="sample-control" data-action="listen">
        <span class="aura-sphere">${icon("wave")}</span>
        <span class="listen-sample">Play Aura’s introduction</span>
      </button>
      <p>${text}</p>${actions}</section>`;
  }
  function panel() {
    if(overlay==="edit") return editor();
    if(overlay==="search") return sheet("Search plan",'<input type="search" id="query" aria-label="Search by name" placeholder="Search by name"><div id="results">'+matches("")+'</div>');
    if(overlay==="voice") return sheet("Voice planner",`<p>Try a sample voice request or type one in. Your microphone stays off in this demo.</p>
      ${button("example",icon("mic")+"“Call the studio at 3 PM”","panel")}
      ${button("add","Type instead","pill primary")}`);
    return auraScreen();
  }
  function stopAudio() {
    narrator.pause();
    narrator.currentTime = 0;
  }
  function audioLabel(label) {
    const sample = sim.querySelector(".listen-sample");
    if(!sample) return;
    sample.textContent = label;
    const orb = sim.querySelector(".aura-sphere");
    orb.classList.toggle("playing",!narrator.paused);
  }
  narrator.onplaying = () => audioLabel("Pause introduction");
  narrator.onended = () => audioLabel("Replay introduction");
  narrator.onpause = () => audioLabel("Resume introduction");
  function render(preserve=false, alignGroup=false) {
    const old = sim.querySelector(".screen");
    const scroll = preserve && old ? old.scrollTop : 0;
    const focus = document.activeElement;
    const focusId = focus?.closest("[data-id]")?.dataset.id;
    const focused = focus?.dataset.action;
    const restore = sim.contains(focus);
    clearTimeout(undoTimer);
    stopAudio();
    const views = {today:todayScreen,plan:planScreen,you:youScreen};
    sim.innerHTML = overlay?panel():`<section class="screen ${preserve?"":"enter"}" aria-label="${page}">${views[page]()}</section>${nav()}`;
    const screen = sim.querySelector(".screen");
    if(screen) screen.scrollTop = scroll;
    if (restore) {
      let next;
      if (preserve && focused) {
        const selector = focusId?'[data-id="'+focusId+'"] ':'';
        const extra = focus.dataset.group?'[data-group="'+focus.dataset.group+'"]':
          focus.dataset.kind?'[data-kind="'+focus.dataset.kind+'"]':"";
        next = sim.querySelector(selector+'[data-action="'+focused+'"]'+extra);
      }
      if(!next && overlay==="search") next = sim.querySelector("#query");
      if(!next && overlay==="edit") next = sim.querySelector("input[name=name]");
      if(!next) next = sim.querySelector("[aria-current=page], .sheet button");
      next?.focus({preventScroll:true});
    }
    if(screen && page==="plan" && expanded && (!preserve || alignGroup)) {
      const head = screen.querySelector("[aria-expanded=true]");
      const bottom = head.parentElement.getBoundingClientRect().bottom;
      if(bottom > screen.getBoundingClientRect().bottom) screen.scrollTop += head.getBoundingClientRect().top - screen.getBoundingClientRect().top - 8;
    }
  }
  function navigate(to,group=null) {
    page = to;
    expanded = group;
    overlay = null;
    render();
  }
  function edit(item) {
    draft = {kind:"task",name:"",time:"",day:0,...item};
    overlay = "edit";
    render();
  }
  sim.addEventListener("submit",e=>{
    e.preventDefault();
    const form = e.target;
    const field = form.elements.namedItem("name");
    if(!field.value.trim()) {
      field.setCustomValidity("Give this item a name.");
      field.reportValidity();
      return;
    }
    const habit = draft.kind==="habit";
    const item = {...draft,name:field.value.trim(),day:habit?0:draft.day,
      time:habit?"":form.elements.namedItem("time").value};
    update(()=>{
      if(item.id) items = items.map(i=>i.id===item.id?item:i);
      else items.unshift({...item,id:nextId++});
      page="plan";
      expanded=item.kind==="event"?"calendar":item.kind;
    },kinds[item.kind]+" saved");
  });
  sim.addEventListener("input",e=>{
    const input=e.target;
    if(input.id==="query") sim.querySelector("#results").innerHTML=matches(input.value);
    if(overlay==="edit") {
      input.setCustomValidity("");
      draft[input.name]=input.value;
    }
  });
  sim.addEventListener("click",async e=>{
    const b=e.target.closest("[data-action]");
    if(!b) return;
    const {action,kind,group,to,day}=b.dataset;
    const item=items.find(i=>i.id===Number(b.closest("[data-id]")?.dataset.id));
    switch(action){
      case "page": navigate(to); break;
      case "expand": expanded=expanded===group?null:group;render(true,true);break;
      case "habits": navigate("plan","habit");break;
      case "tick":
        update(()=>{item.done=!item.done;},item.done?"Reopened":item.kind==="habit"?"Habit logged":"Task completed",true);
        break;
      case "star": update(()=>{item.star=!item.star;},item.star?"Unmarked":"Marked important",true);break;
      case "edit": edit(item);break;
      case "add": edit({kind:kind||"task",star:expanded==="important"});break;
      case "tomorrow": edit({day:1});break;
      case "example": edit({name:"Call the studio",time:"15:00"});break;
      case "kind": draft.kind=kind;render(true);break;
      case "date":
        draft.day=Number(day);
        sim.querySelectorAll("[data-day]").forEach(node=>node.setAttribute("aria-pressed",node===b));
        break;
      case "delete": update(()=>{items=items.filter(i=>i.id!==draft.id);},"Removed");break;
      case "theme": setTheme(!display.hasAttribute("data-dark"));break;
      case "listen":
        if(!narrator.paused) narrator.pause();
        else {
          try { await narrator.play(); }
          catch(error){ if(error.name!=="AbortError") audioLabel("Audio unavailable · Retry"); }
        }
        break;
      case "confirm":{
        const task=pending()[0];
        if(task && task.id===lastId) {
          update(()=>{task.day=1;task.time="09:00";page="today";},"Moved to tomorrow at 9 AM");
        }
        break;
      }
      case "move":lastId=pending()[0].id;overlay="move";render();break;
      case "aura":case "review":case "voice":case "search":overlay=action;render();break;
      case "back":overlay=null;render();break;
    }
  });
  // Keep the viewport mounted when someone tries another phone.
  for(const option of models) option.addEventListener("click",()=>{
    if(handset.dataset.model===option.dataset.phone) return;
    handset.dataset.model=option.dataset.phone;
    models.forEach(m=>m.setAttribute("aria-pressed",m===option));
    handset.classList.remove("turn");
    requestAnimationFrame(()=>handset.classList.add("turn"));
    say(handset.dataset.model==="iphone"?"iPhone 18 Pro Max preview":"Samsung Galaxy S26 Ultra preview");
  });
  handset.addEventListener("animationend",e=>{
    if(e.animationName==="switch-case") handset.classList.remove("turn");
  });
  function setTheme(dark) {
    display.toggleAttribute("data-dark",dark);
    theme.setAttribute("aria-pressed",dark);
    theme.innerHTML=icon(dark?"day":"moon")+"<span>"+(dark?"Day":"Night")+"</span>";
    const inside=sim.querySelector("[data-action=theme]");
    if(inside) inside.innerHTML=icon(dark?"day":"moon");
  }
  theme.onclick=()=>setTheme(!display.hasAttribute("data-dark"));
  dialog.querySelector("#restart").onclick=()=>{reset();say("Sample day restored");};
  let startX,startY;
  sim.addEventListener("touchstart",e=>{
    startX=e.touches[0].clientX;startY=e.touches[0].clientY;
  },{passive:true});
  sim.addEventListener("touchend",e=>{
    if(overlay || e.changedTouches.length!==1 || e.target.closest("input")) return;
    const dx=e.changedTouches[0].clientX-startX,dy=e.changedTouches[0].clientY-startY;
    const tabs=["today","plan","you"];
    if(Math.abs(dx)>55 && Math.abs(dx)>Math.abs(dy)*1.7) {
      const next=tabs[tabs.indexOf(page)+(dx<0?1:-1)];
      if(next) navigate(next);
    }
  },{passive:true});
  function motionState() {
    sky.classList.toggle("quiet",dialog.open || document.hidden || !visible);
  }
  let visible=true;
  if("IntersectionObserver" in window) new IntersectionObserver(entries=>{
    visible=entries[0].isIntersecting;
    motionState();
  }).observe(sky);
  sky.addEventListener("pointermove",e=>{
    if(!reduceMotion.matches && e.pointerType==="mouse") sky.style.setProperty("--drift",(e.clientX/innerWidth-.5)*22+"px");
  });
  document.addEventListener("visibilitychange",()=>{
    if(document.hidden) { narrator.pause(); recording.pause(); }
    motionState();
  });
  launch.onclick=()=>{
    if(dialog.open) return;
    recording.pause();
    if(!page) reset();
    const sun=sky.querySelector(".sunrise").getBoundingClientRect();
    dialog.style.setProperty("--x",sun.left+sun.width/2+"px");
    dialog.style.setProperty("--y",sun.top+sun.height/2+"px");
    dialog.showModal();
    dialog.scrollTop=0;
    motionState();
  };
  function exit() {
    if(dialog.classList.contains("closing")) return;
    stopAudio();
    const finish=()=>{
      dialog.close();
      dialog.classList.remove("closing");
      overlay=null;
      render();
      motionState();
    };
    if(reduceMotion.matches) finish();
    else {
      dialog.classList.add("closing");
      clearTimeout(dismissTimer);
      dismissTimer=setTimeout(finish,225);
    }
  }
  dialog.querySelector(".exit-demo").onclick=exit;
  dialog.addEventListener("cancel",e=>{
    e.preventDefault();
    if(overlay){overlay=null;render();}
    else exit();
  });
  launch.hidden=false;
})();
