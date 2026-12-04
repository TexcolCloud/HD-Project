import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { stripTypeScriptTypes } from "node:module";

async function load(path, bindings = {}) {
  const raw = await readFile(
    new URL("../entry/src/main/ets/" + path, import.meta.url),
    "utf8",
  );
  const exported = [...raw.matchAll(/^export (?:class|function) (\w+)/gm)].map(
    (match) => match[1],
  );
  const source = stripTypeScriptTypes(
    raw
      .replace(/^import[\s\S]*?;[ \t]*(?:\r?\n|$)/gm, "")
      .replace(/^@Observed\s*$/gm, ""),
  ).replace(/^export /gm, "");
  return new Function(
    ...Object.keys(bindings),
    source + "\nreturn {" + exported.join(",") + "};",
  )(...Object.values(bindings));
}
async function controller(Api, effects = {}, photos = {}) {
  const { ReadScope } = await load("features/ReadScope.ets", { Api });
  const { RepairController } = await load(
    "features/repairs/RepairController.ets",
    {
      Api,
      ReadScope,
      ...(await load('services/Labels.ets')),
      util: { generateRandomUUID: () => "key" },
      SubmissionKeys: class {
        clear() {}
        complete() {}
        reserve() {
          return "key";
        }
      },
      VisitWindowDraft: class {
        range() {
          return null;
        }
      },
    },
  );
  return new RepairController(
    {
      setError() {},
      flash() {},
      navigate() {},
      openRepair: async () => {},
      fail: (error) => {
        throw error;
      },
      ...effects,
    },
    photos,
  );
}

test('a confirmed duplicate visitor challenge can advance with a new request signature', async () => {
  const requests = [];
  const Api = { epoch: 1, assertCurrent() {}, post: async (_path, request) => {
    requests.push(request);
    if (!request.confirmDuplicate) throw Object.assign(new Error('duplicate'), {status: 409, code: 'VISITOR_DUPLICATE_CONFIRMATION_REQUIRED'});
    return {id: 'created'};
  }};
  const { ReadScope } = await load('features/ReadScope.ets', { Api });
  const { SubmissionKeys } = await load('services/SubmissionKeys.ets');
  const { LocalDrafts } = await load('services/LocalDrafts.ets');
  const { VisitorController } = await load('features/visitors/VisitorController.ets', { Api, ReadScope, SubmissionKeys, ...(await load('services/Labels.ets')), util: {generateRandomUUID: () => 'key'} });
  const data = new Map();
  const drafts = new LocalDrafts({get: key => data.get(key) || '', put: (key, value) => data.set(key, value), remove: key => data.delete(key)}, 'server', 'user');
  const host = {setError() {}, flash() {}, navigate() {}, confirm: async () => true, fail: e => { throw e; }};
  const visitors = new VisitorController(host);
  visitors.bindDrafts(drafts);
  Object.assign(visitors.state, {visitorName: '虚构访客', visitorPhone: '13800000000', visitedStudentId: '1', visitorPurpose: '测试探访'});
  await visitors.submitVisitor();
  assert.equal(requests.length, 2);
  assert.equal(requests[1].confirmDuplicate, true);
  assert.equal(drafts.hasPending('visitor'), false);
});

test('restored visitor target missing from current authorized choices is never silently replaced', async () => {
  const Api = {epoch: 1, request: async () => ({items: [{id: 'other', roomId: '1'}]})};
  const { ReadScope } = await load('features/ReadScope.ets', {Api});
  const { SubmissionKeys } = await load('services/SubmissionKeys.ets');
  const { VisitorController } = await load('features/visitors/VisitorController.ets', {Api, ReadScope, SubmissionKeys, util: {generateRandomUUID: () => 'key'}});
  const visitors = new VisitorController({setError() {}, fail: e => { throw e; }});
  visitors.state.draftRestored = true;
  visitors.state.visitedStudentId = 'original';
  await visitors.loadStudents();
  assert.equal(visitors.state.visitedStudentId, '');
});

test('leave is written only after explicit confirmation of the current visitor record', async () => {
  const requests = [];
  const visitor = {id: '42', visitorName: '测试访客', buildingName: 'B 栋', roomNo: '302', status: 'VISITING', version: 3};
  const Api = {epoch: 1, assertCurrent() {}, request: async () => ({items: [visitor], total: 1}), post: async (path, request, key) => {requests.push({path, request, key}); return {...visitor, status: 'LEFT', version: 4};}};
  const {ReadScope} = await load('features/ReadScope.ets', {Api});
  const {SubmissionKeys} = await load('services/SubmissionKeys.ets');
  const {VisitorController} = await load('features/visitors/VisitorController.ets', {Api, ReadScope, SubmissionKeys, util: {generateRandomUUID: () => 'key'}});
  let resolve;
  const visitors = new VisitorController({setError() {}, flash() {}, confirm: (title, message) => {
    assert.match(title + message, /测试访客.*B 栋 302/);
    return new Promise(result => {resolve = result;});
  }, fail: error => {throw error;}});
  await visitors.loadVisitors();
  const cancelled = visitors.leave(visitor);
  assert.equal(requests.length, 0);
  await visitors.leave(visitor);
  resolve(false);
  await cancelled;
  assert.equal(requests.length, 0);
  const stale = visitors.leave(visitor);
  visitors.suspendReads();
  resolve(true);
  await stale;
  assert.equal(requests.length, 0);
  const accepted = visitors.leave(visitor);
  resolve(true);
  await accepted;
  assert.deepEqual(requests, [{path: '/visitors/42/leave', request: {expectedVersion: 3}, key: 'key'}]);
});

test('correcting an inspection preserves its original timestamp, association and attachments', async () => {
  const requests = [];
  const inspection = {id: '9', version: 4, roomId: '8', inspectionDate: '2026-11-17', inspectedAt: '2026-11-17T08:10:42Z', round: 'RECHECK', relatedInspectionId: '7', floorScore: 21, deskScore: 23, bedScore: 19, bathroomScore: 22, issueNote: '说明', remediationNote: '', images: [{id: '6'}]};
  const Api = {epoch: 1, assertCurrent() {}, patch: async (path, request) => {requests.push({path, request}); return {totalScore: 84};}};
  const { ReadScope } = await load('features/ReadScope.ets', {Api});
  const { SubmissionKeys } = await load('services/SubmissionKeys.ets');
  const { HygieneController } = await load('features/hygiene/HygieneController.ets', {Api, ReadScope, SubmissionKeys, ...await load('services/Labels.ets'), util: {generateRandomUUID: () => 'key'}});
  const hygiene = new HygieneController({setError() {}, flash() {}, navigate() {}, fail: e => {throw e;}}, {clear() {}});
  await hygiene.correct(inspection);
  assert.equal(hygiene.state.floorScore, '21');
  hygiene.state.floorScore = '20';
  hygiene.state.correctionReason = '核对后修正地面评分';
  await hygiene.submitHygiene();
  assert.deepEqual(requests, [{path: '/hygiene-inspections/9', request: {roomId: '8', expectedVersion: 4, correctionReason: '核对后修正地面评分', inspectionDate: '2026-11-17', inspectedAt: '2026-11-17T08:10:42Z', round: 'RECHECK', floorScore: 20, deskScore: 23, bedScore: 19, bathroomScore: 22, issueNote: '说明', remediationNote: '', relatedInspectionId: '7', imageIds: []}}]);
});

test("latest repair filter wins even when an earlier request completes last in the same login", async () => {
  const responses = [];
  const Api = {
    epoch: 1,
    assertCurrent() {},
    request: (path) =>
      new Promise((resolve) => responses.push({ path, resolve })),
  };
  const repairs = await controller(Api);
  repairs.state.repairFilter = "SUBMITTED";
  const old = repairs.loadRepairs();
  repairs.state.repairFilter = "PROCESSING";
  const current = repairs.loadRepairs();
  responses[1].resolve({ items: [{ id: "processing" }], total: 1 });
  await current;
  responses[0].resolve({ items: [{ id: "submitted" }], total: 8 });
  await old;
  assert.deepEqual(repairs.state.repairs, [{ id: "processing" }]);
  assert.equal(repairs.state.repairTotal, 1);
  assert.equal(repairs.state.listLoading, false);
});

function deferred() {
  let resolve, reject;
  const promise = new Promise((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
}

test("an old repair request cannot clear the current query spinner or surface its error", async () => {
  const oldResponse = deferred(),
    currentResponse = deferred();
  let n = 0;
  const Api = {
    epoch: 1,
    assertCurrent() {},
    request: () => (++n === 1 ? oldResponse.promise : currentResponse.promise),
  };
  const repairs = await controller(Api);
  const old = repairs.loadRepairs();
  const current = repairs.loadRepairs();
  oldResponse.reject(new Error("obsolete request"));
  await old;
  assert.equal(repairs.state.listLoading, true);
  currentResponse.resolve({ items: [], total: 0 });
  await current;
  assert.equal(repairs.state.listLoading, false);
});

test("repair priority filters the list and switching to normal clears the saved urgent reason", async () => {
  const requests = [];
  const drafts = [];
  const Api = {
    epoch: 1,
    assertCurrent() {},
    request: async (path) => {
      requests.push(new URL(path, "http://example.invalid").searchParams);
      return { items: [], total: 0 };
    },
  };
  const repairs = await controller(Api);
  repairs.state.repairPriorityFilter = "URGENT";
  repairs.state.repairFilter = "SUBMITTED";
  await repairs.loadRepairs();
  assert.equal(requests[0].get("priority"), "URGENT");
  assert.equal(requests[0].get("status"), "SUBMITTED");
  repairs.state.repairPriorityFilter = "";
  await repairs.loadRepairs();
  assert.equal(requests[1].has("priority"), false);

  repairs.bindDrafts({
    read: () => "",
    hasPending: () => false,
    save: (_, value) => drafts.push(JSON.parse(value)),
  });
  repairs.state.repairTitle = "水管爆裂";
  repairs.setPriority("URGENT");
  assert.equal(drafts.at(-1).repairPriority, "URGENT");
  repairs.state.repairUrgentReason = "水管爆裂急需关阀";
  repairs.setPriority("NORMAL");
  assert.equal(repairs.state.repairPriority, "NORMAL");
  assert.equal(repairs.state.repairUrgentReason, "");
  assert.equal(drafts.at(-1).repairPriority, "NORMAL");
  assert.equal(drafts.at(-1).repairUrgentReason, "");
});

test("homepage preview arriving after navigation cannot replace the full repair list", async () => {
  const preview = deferred();
  const Api = {
    epoch: 1,
    assertCurrent() {},
    request: async (path) => {
      if (path === "/statistics/overview") return { openRepairs: 8 };
      if (path.includes("pageSize=3")) return preview.promise;
      return { items: [{ id: "full-list-row" }], total: 35 };
    },
  };
  const repairs = await controller(Api);
  const { ReadScope } = await load("features/ReadScope.ets", { Api });
  const { pendingRepairPaths, prioritizedPendingRepairs } = await load(
    "services/PendingRepairs.ets",
  );
  const { HomeController } = await load("features/home/HomeController.ets", {
    Api,
    ReadScope,
    pendingRepairPaths,
    prioritizedPendingRepairs,
  });
  const home = new HomeController({
    fail: (error) => {
      throw error;
    },
  });
  home.manager = true;
  const homeRead = home.loadHome();
  await new Promise((resolve) => setImmediate(resolve));
  await repairs.loadRepairs();
  preview.resolve({
    items: [{ id: "preview-row", submittedAt: "2026-11-12T00:00:00Z" }],
    total: 8,
  });
  await homeRead;
  assert.deepEqual(repairs.state.repairs, [{ id: "full-list-row" }]);
  assert.equal(repairs.state.repairTotal, 35);
  assert.equal(repairs.state.listLoading, false);
  assert.deepEqual(
    home.state.repairs.map((row) => row.id),
    ["preview-row"],
  );
});

test("reset retires outstanding reads before another feature session uses the same controller", async () => {
  const response = deferred();
  const Api = { epoch: 1, assertCurrent() {}, request: () => response.promise };
  const repairs = await controller(Api);
  const loading = repairs.loadRepairs();
  repairs.reset();
  repairs.state.repairSearch = "new draft";
  response.resolve({ items: [{ id: "old session" }], total: 1 });
  await loading;
  assert.deepEqual(repairs.state.repairs, []);
  assert.equal(repairs.state.repairSearch, "new draft");
  assert.equal(repairs.state.listLoading, false);
});

test("reset also retires an in-flight repair submission without clearing a new draft or navigating", async () => {
  const response = deferred();
  let navigated = false;
  const Api = { epoch: 1, assertCurrent() {}, post: () => response.promise };
  const repairs = await controller(
    Api,
    {
      openRepair: async () => {
        navigated = true;
      },
    },
    { clear() {} },
  );
  Object.assign(repairs.state, {
    repairTitle: "水管漏水",
    repairDescription: "洗手池水管漏水",
    contactPhone: "13800001234",
    contactName: "演示学生",
  });
  const saving = repairs.submitRepair();
  repairs.reset();
  repairs.state.repairTitle = "new draft";
  response.resolve({ id: "old-repair" });
  await saving;
  assert.equal(repairs.state.repairTitle, "new draft");
  assert.equal(navigated, false);
});

test("a list completion does not dismiss a newer detail progress indicator", async () => {
  const list = deferred(),
    detail = deferred();
  const Api = {
    epoch: 1,
    assertCurrent() {},
    request: (path) =>
      path.startsWith("/repairs?page=")
        ? list.promise
        : path.endsWith("/events")
          ? Promise.resolve([])
          : detail.promise,
  };
  const repairs = await controller(Api);
  const listRead = repairs.loadRepairs();
  const detailRead = repairs.loadDetail({ id: "detail-order" });
  list.resolve({ items: [], total: 0 });
  await listRead;
  assert.equal(repairs.state.detailLoading, true);
  detail.resolve({ id: "detail-order", title: "门锁松动" });
  await detailRead;
  assert.equal(repairs.state.detailLoading, false);
  assert.equal(repairs.state.selected.id, "detail-order");
});

test("leaving a workspace retires a late read error before it can paint the next page", async () => {
  const response = deferred();
  const failures = [];
  const Api = { epoch: 1, request: () => response.promise };
  const repairs = await controller(Api, {
    fail: (error) => failures.push(error.message),
  });
  const loading = repairs.loadRepairs();
  repairs.suspendReads();
  response.reject(new Error("离开的工单列表错误"));
  await loading;
  assert.deepEqual(failures, []);
  assert.equal(repairs.state.listLoading, false);
});

test("detail A → close → A ignores the first response even though the order ID matches", async () => {
  const first = deferred(),
    second = deferred();
  let reads = 0;
  const Api = {
    epoch: 1,
    request: (path) =>
      path.endsWith("/events")
        ? Promise.resolve([{ id: "new-event" }])
        : ++reads === 1
          ? first.promise
          : second.promise,
  };
  const repairs = await controller(Api);
  const oldRead = repairs.loadDetail({ id: "A" });
  repairs.suspendReads();
  const currentRead = repairs.loadDetail({ id: "A" });
  second.resolve({ id: "A", title: "new detail" });
  await currentRead;
  first.resolve({ id: "A", title: "old detail" });
  await oldRead;
  assert.equal(repairs.state.selected.title, "new detail");
  assert.deepEqual(repairs.state.events, [{ id: "new-event" }]);
  assert.equal(repairs.state.detailLoading, false);
});

test("closing a page still forwards a current-session expiry to the session owner", async () => {
  const response = deferred(),
    failures = [];
  const Api = { epoch: 1, request: () => response.promise };
  const repairs = await controller(Api, {
    fail: (error) => failures.push(error.status),
  });
  const loading = repairs.loadRepairs();
  repairs.suspendReads();
  Api.epoch = 2;
  response.reject(
    Object.assign(new Error("session expired"), {
      status: 401,
      sessionEpoch: 2,
    }),
  );
  await loading;
  assert.deepEqual(failures, [401]);
});

test("current residence refresh survives leaving the homepage while its previews stop", async () => {
  const room = deferred();
  const requests = [];
  const Api = {
    epoch: 1,
    request: (path) => {
      requests.push(path);
      return room.promise;
    },
  };
  const { ReadScope } = await load("features/ReadScope.ets", { Api });
  const { HomeController } = await load("features/home/HomeController.ets", {
    Api,
    ReadScope,
  });
  const home = new HomeController({
    fail: (error) => {
      throw error;
    },
  });
  const loading = home.loadHome();
  home.suspendReads();
  room.resolve({ id: "current-room", roomNo: "A302" });
  await loading;
  assert.equal(home.state.room?.id, "current-room");
  assert.deepEqual(requests, ["/me/room"]);
  assert.equal(home.state.loading, false);
});

test("a RESULT upload begun for task A cannot enter task B after action draft changes", async () => {
  const uploaded = deferred();
  const Api = {
    epoch: 1,
    token: "manager",
    choose: async () => ["result-for-A"],
    upload: () => uploaded.promise,
  };
  const { PhotoDraftController } = await load(
    "features/photos/PhotoDraftController.ets",
    { Api },
  );
  const photos = new PhotoDraftController((error) => {
    throw error;
  });
  const repairs = await controller(Api, {}, photos);
  const unsubscribe = photos.subscribe((snapshot) =>
    repairs.photoChanged(snapshot),
  );
  repairs.state.selected = { id: "A" };
  await repairs.beginAction("finish");
  const pending = photos.choose("RESULT", {});
  await new Promise((resolve) => setImmediate(resolve));
  repairs.state.selected = { id: "B" };
  await repairs.beginAction("finish");
  uploaded.resolve({ uri: "result-for-A", asset: { id: "asset-for-A" } });
  await pending;
  assert.equal(repairs.state.selected.id, "B");
  assert.deepEqual(repairs.state.resultPhotos, []);
  assert.equal(repairs.state.uploading, false);
  unsubscribe();
});

test("starting another inspection recheck retires the prior room photo draft", async () => {
  const Api = {
    epoch: 1,
    choose: async () => ["photo-for-room-A"],
    upload: async (uri) => ({ uri, asset: { id: "A-photo" } }),
  };
  const { ReadScope } = await load("features/ReadScope.ets", { Api });
  const { PhotoDraftController } = await load(
    "features/photos/PhotoDraftController.ets",
    { Api },
  );
  const { HygieneController } = await load(
    "features/hygiene/HygieneController.ets",
    {
      Api,
      ReadScope,
      util: { generateRandomUUID: () => "key" },
      SubmissionKeys: class {
        clear() {}
      },
      today: () => "2026-11-12",
      beijingClock: () => "10:30",
    },
  );
  const photos = new PhotoDraftController((error) => {
    throw error;
  });
  const hygiene = new HygieneController({navigate() {}, confirm: async () => true}, photos);
  const unsubscribe = photos.subscribe((snapshot) =>
    hygiene.photoChanged(snapshot),
  );
  await photos.choose("INSPECTION", {});
  assert.equal(hygiene.state.inspectionPhotos.length, 1);
  await hygiene.recheck({ id: "inspection-B", roomId: "B", round: "ROUTINE" });
  assert.equal(hygiene.state.inspectionRoomId, "B");
  assert.deepEqual(hygiene.state.inspectionPhotos, []);
  unsubscribe();
});

test("the login room is available immediately and an old room refresh cannot enter a new account", async () => {
  const room = deferred();
  const Api = { epoch: 1, request: () => room.promise };
  const { ReadScope } = await load("features/ReadScope.ets", { Api });
  const { HomeController } = await load("features/home/HomeController.ets", {
    Api,
    ReadScope,
  });
  const home = new HomeController({
    fail: (error) => {
      throw error;
    },
  });
  home.initialize({ role: "STUDENT", currentRoom: { id: "A" } });
  assert.equal(home.state.room.id, "A");
  const old = home.loadHome();
  home.reset();
  Api.epoch++;
  home.initialize({ role: "STUDENT", currentRoom: { id: "B" } });
  room.resolve({ id: "old-A" });
  await old;
  assert.equal(home.state.room.id, "B");
});

test('a linked recheck returns the saved inspection and the originating remediation once', async () => {
  const Api = {epoch:1, assertCurrent(){}, post:async (_path, body) => ({...body, id:'new', totalScore:80})};
  const {ReadScope} = await load('features/ReadScope.ets',{Api});
  const {SubmissionKeys} = await load('services/SubmissionKeys.ets');
  const {HygieneController} = await load('features/hygiene/HygieneController.ets',{Api, ReadScope, SubmissionKeys, ...await load('services/Labels.ets'), util:{generateRandomUUID:()=> 'key'}});
  const pages=[], results=[];
  const hygiene = new HygieneController({setError(){},flash(){},navigate: page=>pages.push(page),fail:e=>{throw e;}},{clear(){}});
  hygiene.onRecheckSaved = (taskId,saved)=>results.push([taskId,saved.id,saved.relatedInspectionId,saved.totalScore]);
  await hygiene.recheck({id:'source',roomId:'room',round:'ROUTINE'},'task');
  Object.assign(hygiene.state,{targetChecked:true, floorScore:'20',deskScore:'20',bedScore:'20',bathroomScore:'20'});
  await hygiene.submitHygiene();
  assert.deepEqual(pages,['hygiene-create']);
  assert.deepEqual(results,[['task','new','source',80]]);
  assert.equal(hygiene.returnRemediationId,'');
});

test('adopting and undoing a repair suggestion persist the draft and preserve the student contact default', async()=>{
  const repairs=await controller({epoch:1},{},{clear(){}});
  repairs.initializeContact('王同学');
  Object.assign(repairs.state,{repairTitle:'手写标题',repairDescription:'手写描述',repairCategory:'NETWORK',ai:{title:'建议标题',summary:'建议描述',category:'OTHER'}});
  const saved=[];
  repairs.saveDraft=()=>saved.push([repairs.state.repairTitle,repairs.state.repairDescription,repairs.state.repairCategory]);
  repairs.adoptSuggestion();repairs.adoptSuggestion();repairs.undoSuggestion();
  assert.deepEqual(saved,[['建议标题','建议描述','OTHER'],['手写标题','手写描述','NETWORK']]);
  repairs.state.contactName='临时联系人';
  repairs.discardDraft();
  assert.equal(repairs.state.contactName,'王同学');assert.equal(repairs.state.ai,null);
});

test('student home loads the open remediation preview and total within its read scope',async()=>{
  const pending=deferred(), requests=[];
  const Api={epoch:1,request:async(path)=>{
    requests.push(path);
    if(path.startsWith('/hygiene-remediations'))return pending.promise;
    return path==='/me/room'?{id:'room'}:{items:[]};
  }};
  const {ReadScope}=await load('features/ReadScope.ets',{Api});
  const {HomeController}=await load('features/home/HomeController.ets',{Api,ReadScope});
  const home=new HomeController({fail:e=>{throw e}});
  const task={id:'task',issueNote:'清理地面',overdue:true};
  pending.resolve({items:[task],total:8});
  await home.loadHome();assert.ok(requests.includes('/hygiene-remediations?status=OPEN&pageSize=5'));
  assert.deepEqual(home.state.openRemediations,[task]);assert.equal(home.state.openTotal,8);
  const late=deferred(); Api.request=path=>path==='/me/room'?{}:late.promise;
  const refresh=home.loadHome();await Promise.resolve();home.suspendReads();late.resolve({items:[],total:0});await refresh;
  assert.deepEqual(home.state.openRemediations,[task]);
});

test('routine inspection starts without a target and advances only within the same active floor',async()=>{
  const room={id:'r2',roomNo:'2',floorNo:1,buildingId:'a',enabled:true};
  const rooms=[{...room,id:'r10',roomNo:'10'},{...room,id:'off',roomNo:'3',enabled:false},{...room,id:'other',roomNo:'4',buildingId:'b'},room];
  const posts=[], pages=[], notices=[];
  const Api={epoch:1,assertCurrent(){},request:async path=>path.startsWith('/rooms?')?{items:rooms,total:4}:{items:[],total:0},post:async(_p,body,key)=>{posts.push([body,key]);return {...body,totalScore:92}}};
  const {ReadScope}=await load('features/ReadScope.ets',{Api}),{SubmissionKeys}=await load('services/SubmissionKeys.ets');
  let sequence=0;
  const {HygieneController}=await load('features/hygiene/HygieneController.ets',{Api,ReadScope,SubmissionKeys,...await load('services/Labels.ets'),util:{generateRandomUUID:()=>String(++sequence)}});
  const hygiene=new HygieneController({setError(){},flash:m=>notices.push(m),navigate:p=>pages.push(p),fail:e=>{throw e}},{clear(){}});
  hygiene.beginDraft();await hygiene.loadRooms();assert.equal(hygiene.state.inspectionRoomId,'');assert.equal(hygiene.state.targetChecked,false);
  await hygiene.chooseRoom('r2');hygiene.state.issueNote='旧房间记录';await hygiene.submitHygiene(true);
  assert.equal(hygiene.state.inspectionRoomId,'r10');assert.equal(hygiene.state.issueNote,'');assert.equal(hygiene.state.targetChecked,true);
  await hygiene.submitHygiene(true);
  assert.equal(hygiene.state.inspectionRoomId,'');assert.deepEqual(pages,[]);assert.equal(notices.at(-1),'本层已查完，请选择其他楼层或宿舍');
  assert.deepEqual(posts.map(([b])=>b.roomId),['r2','r10']);assert.notEqual(posts[0][1],posts[1][1]);
});

test('visitor search requires an explicit choice, verifies restored targets and ignores late contact results',async()=>{
  const target={id:'s',roomId:'r',roomNo:'303',name:'学生'}, late=deferred(), phone=deferred(), paths=[];
  const Api={epoch:1,request:async path=>{
    paths.push(path);
    if(path==='/students/s')return target;
    return path.includes('older')?late.promise:{items:[],total:0};
  },post:()=>phone.promise};
  const {ReadScope}=await load('features/ReadScope.ets',{Api}),{SubmissionKeys}=await load('services/SubmissionKeys.ets');
  const {VisitorController}=await load('features/visitors/VisitorController.ets',{Api,ReadScope,SubmissionKeys,util:{generateRandomUUID:()=> 'key'}});
  const v=new VisitorController({setError(){},fail:e=>{throw e}});
  v.state.targetSearch='older';const first=v.loadStudents();v.state.targetSearch='303';await v.loadStudents();
  late.resolve({items:[target]});await first;
  assert.deepEqual(v.state.students,[]);assert.equal(v.state.visitedStudentId,'');
  assert.ok(paths.includes('/students?pageSize=30&occupancy=ASSIGNED&q=303'));
  Object.assign(v.state,{draftRestored:true,visitedStudentId:'s'});await v.loadStudents();
  assert.equal(v.state.target?.id,'s');assert.equal(v.state.visitedStudentId,'s');
  let shown=false;const revealing=v.contact({id:'v'},async()=>{shown=true;});
  v.suspendReads();phone.resolve({phone:'test-only'});await revealing;
  assert.equal(shown,false);
});

test('repair suggestions use the current title and description, reject stale results and preserve the original on undo', async () => {
  const pending = deferred();
  const bodies = [];
  const Api = {epoch: 1, token: 'session', post: async (_path, body) => {
    bodies.push(body);
    return pending.promise;
  }};
  const repairs = await controller(Api);
  repairs.editRepairText('原始标题', '洗手池一直漏水');
  repairs.state.aiConsent = true;
  const active = repairs.suggest();
  repairs.editRepairText('更新的标题', repairs.state.repairDescription);
  const suggestion = {title: '建议标题', summary: '建议描述', category: 'UTILITIES'};
  pending.resolve(suggestion);
  await active;
  assert.equal(bodies[0].description, '标题：原始标题\n现象描述：洗手池一直漏水');
  assert.equal(repairs.state.ai, null);
  await repairs.suggest();
  repairs.adoptSuggestion();
  repairs.editRepairText('采纳后修改', '更新的故障描述');
  assert.equal(repairs.state.aiAdopted, false);
  await repairs.suggest();
  repairs.adoptSuggestion();
  repairs.undoSuggestion();
  assert.equal(repairs.state.repairTitle, '更新的标题');
  assert.equal(repairs.state.repairDescription, '洗手池一直漏水');
});
