import { TaskTransfer } from "../dispatch/TaskTransfer";
import { DraftNotice } from "../DraftNotice";
import { serviceLabel, serviceField, servicePrimary, serviceSecondary, serviceSection, serviceEmpty, serviceDetail, repairStatusColor, serviceUrgentBadge } from '../../components/ServiceParts';
import { User, Room, Repair, RepairEvent, FileAsset } from '../../models/ApiModels';
import { statusLabel, categoryLabel, actionLabel, dateText, appointment, statusPrefix, mobilePhoneInputError } from '../../services/Labels';
import { palette } from '../../components/Palette';
import { SecureImage } from '../../components/SecureImage';
import { WorkspaceHost, emptyWorkspaceHost } from '../WorkspaceHost';
import { PhotoDraftController } from '../photos/PhotoDraftController';
import { PhotoAttachments } from '../photos/PhotoAttachments';
import { DispatchController } from '../dispatch/DispatchController';
import { VisitWindowFields, VisitWindowDraft } from '../visits/VisitWindowFields';
import { VisitArrangement } from '../visits/VisitArrangement';
import { ManagerAssist } from '../assist/ManagerAssist';
import { StudentPlaceCheck } from '../mobility/StudentPlaceCheck';
import { RepairReminders } from '../mobility/RepairReminders';
import { RepairController, RepairState } from './RepairController';
interface RepairCardArgs { order: Repair; }

@Component
export struct RepairWorkspace {
  @State private showPlace: boolean = false;
  @ObjectLink state: RepairState;
  @Prop page: string = 'home';
  @Prop night: boolean = false;
  user: User | null = null;
  host: WorkspaceHost = emptyWorkspaceHost();
  photoDrafts: PhotoDraftController = new PhotoDraftController((error: Error): void => this.host.fail(error));
  controller: RepairController = new RepairController(this.host, this.photoDrafts);
  dispatch: DispatchController = new DispatchController();
  @Prop room: Room | null = null;
  private manager(): boolean { return this.user?.role === 'MANAGER'; }
  private surface(): string { return palette(this.night).surface; }

  private ink(): string { return palette(this.night).ink; }

  private muted(): string { return palette(this.night).muted; }

  private line(): string { return palette(this.night).line; }

  private soft(): string { return palette(this.night).soft; }

  private accent(): string { return palette(this.night).accent; }

  private onPrimary(): string { return palette(this.night).onPrimary; }

  @Builder
  private RepairCard($$: RepairCardArgs) {
    Column({space: 10}) {
      Row({space: 8}) {
        Text($$.order.orderNo).fontSize(14).fontColor(this.muted()).layoutWeight(1)
        if ($$.order.priority === 'URGENT') { serviceUrgentBadge({night: this.night}) }
        Text(statusPrefix($$.order.status) + statusLabel($$.order.status)).fontSize(14).fontColor(repairStatusColor($$.order.status, this.night)).padding({left: 8, right: 8, top: 3, bottom: 3})
          .backgroundColor(this.soft()).borderRadius(3)
      }.width('100%')
      Text($$.order.title).fontSize(18).fontWeight(FontWeight.Medium).fontColor(this.ink()).width('100%')
      if ($$.order.urgentReason) {
        Text('加急原因：' + $$.order.urgentReason).fontSize(14).fontColor(palette(this.night).danger)
          .maxLines(1).textOverflow({overflow: TextOverflow.Ellipsis}).width('100%')
      }
      Text($$.order.buildingName + ' ' + $$.order.roomNo + ' · ' + categoryLabel($$.order.category)).fontSize(14).fontColor(this.muted()).width('100%')
      if (!this.manager()) {
        Text(appointment($$.order).label + (appointment($$.order).window ? ' · ' + appointment($$.order).window : ''))
          .fontSize(14).lineHeight(22).fontColor(this.accent()).width('100%')
      }
      Row() {
        Text(dateText($$.order.submittedAt)).fontSize(14).fontColor(this.muted()).layoutWeight(1)
        Text('查看进度 →').fontSize(14).fontColor(this.accent())
      }.width('100%')
    }.padding({top: 18, bottom: 18}).width('100%').alignItems(HorizontalAlign.Start)
      .border({width: {bottom: 1}, color: this.line()}).clickEffect({ level: ClickEffectLevel.LIGHT, scale: 0.99 }).accessibilityDescription('双击查看详情').onClick(() => this.host.openRepair($$.order))
  }

  @Builder
  private Uploads(usage: string) {
    PhotoAttachments({usage: usage, controller: this.photoDrafts, night: this.night, disabled: this.state.busy})
  }

  @Builder
  private RepairCreate() {
    Column({space: 0}) {
      DraftNotice({restored: this.state.draftRestored, blocked: this.state.draftBlocked, night: this.night, onDiscard: () => this.controller.discardDraft()})
      serviceDetail({label: '报修宿舍', value: this.room ? this.room.buildingName + ' ' + this.room.roomNo : '尚未关联宿舍', night: this.night})
      serviceField({label: '报修标题 *', value: this.state.repairTitle, change: (v: string)  => this.controller.editRepairText(v, this.state.repairDescription), placeholder: '例如：洗手池排水缓慢', night: this.night, page: this.page})
      serviceLabel({text: '故障分类', night: this.night})
      Select([{value: '其他'}, {value: '水电'}, {value: '门窗家具'}, {value: '网络'}])
        .selected(['OTHER', 'UTILITIES', 'FURNITURE', 'NETWORK'].indexOf(this.state.repairCategory)).value(categoryLabel(this.state.repairCategory)).width('100%').height(50)
        .fontColor(this.ink()).backgroundColor(this.surface()).border({width: 1, color: palette(this.night).outline}).borderRadius(4)
        .optionBgColor(palette(this.night).surface).optionFontColor(palette(this.night).ink).onSelect((index: number) => { this.state.repairCategory = ['OTHER', 'UTILITIES', 'FURNITURE', 'NETWORK'][index]; this.controller.saveDraft(); }).margin({top: 8, bottom: 20})
      serviceField({label: '故障描述 *', value: this.state.repairDescription, change: (v: string)  => this.controller.editRepairText(this.state.repairTitle, v), placeholder: '说明发生位置、现象和持续时间', multiline: true, night: this.night, page: this.page})
      this.Uploads('REPORT')
      Column({space: 12}) {
        Text('报修填写助手（AI）').fontSize(18).fontWeight(FontWeight.Medium).fontColor(this.ink()).width('100%')
        if (this.user?.aiConfigured === false) {
          Text('当前服务端未配置 AI 密钥，请直接人工填写。').fontSize(14).fontColor(this.muted())
        } else {
          Text('根据本次描述和最多3张所选图片整理建议，核对后再采纳。').fontSize(14).fontColor(this.muted()).lineHeight(22).width('100%')
          Row({space: 8}) {
            Checkbox({name: 'analysis-consent'}).select(this.state.aiConsent).selectedColor(this.accent()).onChange((v: boolean) => this.state.aiConsent = v)
            Text('同意将本次故障描述与所选图片发送给AI服务分析').fontSize(14).fontColor(this.ink()).layoutWeight(1).lineHeight(22).constraintSize({minHeight:48}).onClick(() => this.state.aiConsent = !this.state.aiConsent)
          }.width('100%')
        }
        Button(this.state.aiBusy ? '正在整理…' : 'AI 帮我完善', {type: ButtonType.Normal}).id('repair-ai').height(48).width('100%').fontSize(16)
          .backgroundColor(this.surface()).fontColor(this.ink()).borderRadius(4).enabled(this.user?.aiConfigured !== false && !this.state.aiBusy && !this.state.aiAdopted && !this.state.uploading && !this.state.busy).onClick(() => this.controller.suggest())
        if (this.state.aiError) { Text(this.state.aiError).fontSize(14).fontColor(this.night ? '#F1A99C' : '#A13E37').lineHeight(22).width('100%') }
        if (this.state.ai) {
          Text('AI建议，请核对').fontSize(14).fontColor(this.accent()).width('100%')
          Text(this.state.ai.title + '\n' + categoryLabel(this.state.ai.category) + '\n' + this.state.ai.summary).fontSize(14).fontColor(this.ink()).lineHeight(24).width('100%')
          if (this.state.ai.riskTags.length > 0) { Text('风险提示：' + this.state.ai.riskTags.join(' · ')).fontSize(14).fontColor(this.ink()).width('100%') }
          if (this.state.ai.uncertainty) { Text(this.state.ai.uncertainty).fontSize(14).fontColor(this.muted()).width('100%') }
          ForEach(this.state.ai.questions, (question: string) => { Text('待补充：' + question).fontSize(14).fontColor(this.muted()).width('100%') })
          if (!this.state.aiAdopted) {
            Button('采纳建议', {type: ButtonType.Normal}).height(48).width('100%').fontSize(16).backgroundColor(this.surface()).fontColor(this.ink()).borderRadius(4)
              .onClick(() => this.controller.adoptSuggestion())
          }
        }
        if (this.state.manualRepair) {
          Button('撤销采纳，恢复原文', {type: ButtonType.Normal}).height(48).width('100%').fontSize(16).backgroundColor(this.surface()).fontColor(this.ink()).borderRadius(4)
            .onClick(() => this.controller.undoSuggestion())
        }
      }.padding({top: 16, bottom: 16}).width('100%').alignItems(HorizontalAlign.Start).border({width: {top: 1}, color: this.line()}).margin({bottom: 24})
      serviceLabel({text: '紧急程度', night: this.night})
      Select([{value: '一般'}, {value: '加急'}]).selected(this.state.repairPriority === 'URGENT' ? 1 : 0).value(this.state.repairPriority === 'URGENT' ? '加急' : '一般').width('100%').height(50)
        .fontColor(this.ink()).backgroundColor(this.surface()).border({width: 1, color: palette(this.night).outline}).borderRadius(4)
        .optionBgColor(palette(this.night).surface).optionFontColor(palette(this.night).ink).onSelect((index: number) => this.controller.setPriority(index === 1 ? 'URGENT' : 'NORMAL')).margin({top: 8, bottom: 20})
      if (this.state.repairPriority === 'URGENT') { serviceField({label: '加急原因 *', value: this.state.repairUrgentReason, change: (v: string)  => { this.state.repairUrgentReason = v; this.controller.saveDraft(); }, placeholder: '请说明加急原因', multiline: true, night: this.night, page: this.page}) }
      serviceField({label: '联系人 *', value: this.state.contactName, change: (v: string)  => { this.state.contactName = v; this.controller.saveDraft(); }, placeholder: '方便宿管联系的姓名', night: this.night, page: this.page})
      serviceField({label: '联系电话 *', value: this.state.contactPhone, change: (v: string) => {
        this.state.contactPhone = v;
        this.state.phoneError = mobilePhoneInputError(v);
        this.controller.saveDraft();
      }, error: this.state.phoneError,
        placeholder: '请输入11位手机号', inputType: InputType.PhoneNumber, night: this.night, page: this.page})
      VisitWindowFields({draft: this.state.visitDraft, night: this.night, onChange: (draft: VisitWindowDraft) => { this.state.visitDraft = draft; this.controller.saveDraft(); }})
      serviceSecondary({label: this.showPlace ? '收起宿舍位置核对' : '核对宿舍位置', click: () => { this.showPlace = !this.showPlace; }, night: this.night, full: true, busy: this.state.busy})
      Blank().height(12)
      if (this.showPlace) { StudentPlaceCheck({room: this.room, night: this.night, onUnauthorized: (error: Error) => this.host.fail(error)}) }
      servicePrimary({label: '提交报修', click: () => this.controller.submitRepair(), night: this.night, page: this.page, busy: this.state.busy, uploading: this.state.uploading, enabled: !!this.room})
    }.width('100%').alignItems(HorizontalAlign.Start)
  }

  @Builder
  private Repairs() {
    Column({space: 0}) {
      Row({space: 8}) {
        TextInput({text: this.state.repairSearch, placeholder: '搜索工单或宿舍'}).id('repair-search').layoutWeight(1).height(48)
          .fontSize(16).fontColor(this.ink()).placeholderColor(this.muted()).backgroundColor(this.surface()).border({width: 1, color: palette(this.night).outline}).borderRadius(4)
          .onChange((v: string) => this.state.repairSearch = v).onSubmit(() => { this.state.repairPage = 1; this.controller.loadRepairs(); })
        serviceSecondary({label: '查询', click: () => { this.state.repairPage = 1; this.controller.loadRepairs(); }, night: this.night, busy: this.state.busy})
      }.width('100%').margin({bottom: 12})
      Select([{value: '全部状态'}, {value: '待受理'}, {value: '已接单'}, {value: '处理中'}, {value: '待确认'}, {value: '已完成'}, {value: '已取消'}, {value: '已驳回'}])
        .selected(['', 'SUBMITTED', 'ACCEPTED', 'PROCESSING', 'PENDING_CONFIRMATION', 'COMPLETED', 'CANCELLED', 'REJECTED'].indexOf(this.state.repairFilter))
        .value(this.state.repairFilter ? statusLabel(this.state.repairFilter) : '全部状态').border({width: 1, color: palette(this.night).outline}).height(48).width('100%').backgroundColor(this.surface()).fontColor(this.ink()).borderRadius(4)
        .optionBgColor(palette(this.night).surface).optionFontColor(palette(this.night).ink).onSelect((index: number) => {
          this.state.repairFilter = ['', 'SUBMITTED', 'ACCEPTED', 'PROCESSING', 'PENDING_CONFIRMATION', 'COMPLETED', 'CANCELLED', 'REJECTED'][index];
          this.state.repairPage = 1; this.controller.loadRepairs();
        }).margin({bottom: 12})
      Select([{value: '全部紧急程度'}, {value: '加急'}, {value: '一般'}])
        .selected(['', 'URGENT', 'NORMAL'].indexOf(this.state.repairPriorityFilter))
        .value(this.state.repairPriorityFilter === 'URGENT' ? '加急' : this.state.repairPriorityFilter === 'NORMAL' ? '一般' : '全部紧急程度')
        .accessibilityText('按紧急程度筛选').border({width: 1, color: palette(this.night).outline}).height(48).width('100%')
        .backgroundColor(this.surface()).fontColor(this.ink()).borderRadius(4)
        .optionBgColor(palette(this.night).surface).optionFontColor(palette(this.night).ink).onSelect((index: number) => {
          this.state.repairPriorityFilter = ['', 'URGENT', 'NORMAL'][index];
          this.state.repairPage = 1; this.controller.loadRepairs();
        }).margin({bottom: 18})
      if (!this.manager()) { servicePrimary({label: '提交报修', click: () => this.host.navigate('repair-create'), night: this.night, page: this.page, busy: this.state.busy, uploading: this.state.uploading, enabled: !!this.room}); Blank().height(18) }
      Text('共 ' + this.state.repairTotal + ' 条记录').fontSize(14).fontColor(this.muted()).width('100%').margin({bottom: 12})
      if (!this.state.repairs.length && !this.state.listLoading) { serviceEmpty({message: '暂无符合条件的工单，请调整筛选条件。', night: this.night}) }
      ForEach(this.state.repairs, (item: Repair) => { this.RepairCard({order: item}) }, (item: Repair) => item.id + ':' + item.version)
      Row({space: 12}) {
        Button('上一页', {type: ButtonType.Normal}).height(48).layoutWeight(1).backgroundColor(this.surface()).fontColor(this.ink()).borderRadius(4)
          .enabled(this.state.repairPage > 1 && !this.state.listLoading).onClick(() => { this.state.repairPage--; this.host.scrollTop?.(); this.controller.loadRepairs(); })
        Text(String(this.state.repairPage)).fontSize(14).fontColor(this.muted())
        Button('下一页', {type: ButtonType.Normal}).height(48).layoutWeight(1).backgroundColor(this.surface()).fontColor(this.ink()).borderRadius(4)
          .enabled(this.state.repairPage * 10 < this.state.repairTotal && !this.state.listLoading).onClick(() => { this.state.repairPage++; this.host.scrollTop?.(); this.controller.loadRepairs(); })
      }.width('100%').margin({top: 12})
    }.width('100%').alignItems(HorizontalAlign.Start)
  }

  @Builder
  private Visit() {
    VisitArrangement({repair: this.state.selected, manager: this.manager(), userId: this.user?.id || '', night: this.night,
      onSaved: (repair: Repair) => { this.host.openRepair(repair); this.dispatch.refresh(false); }, onUnauthorized: (error: Error) => this.host.fail(error)})
  }

  @Builder
  private RepairDetail() {
    if (this.state.selected) {
    Column({space: 0}) {
      Row({space: 8}) {
        Text(this.state.selected.orderNo).fontSize(14).fontColor(this.muted()).layoutWeight(1)
        if (this.state.selected.priority === 'URGENT') { serviceUrgentBadge({night: this.night}) }
        Text(statusPrefix(this.state.selected.status) + statusLabel(this.state.selected.status)).fontSize(14).fontColor(repairStatusColor(this.state.selected.status, this.night)).padding(6).backgroundColor(this.soft()).borderRadius(3)
      }.width('100%')
      Text(this.state.selected.title).fontSize(28).fontWeight(FontWeight.Medium).fontColor(this.ink()).lineHeight(38)
        .width('100%').margin({top: 16, bottom: 20})
      if (!this.manager()) { this.Visit() }
      serviceDetail({label: '报修宿舍', value: this.state.selected.buildingName + ' ' + this.state.selected.roomNo, night: this.night})
      serviceDetail({label: '报修学生', value: this.state.selected.reporterName, night: this.night})
      serviceDetail({label: '故障分类', value: categoryLabel(this.state.selected.category), night: this.night})
      serviceDetail({label: '紧急程度', value: this.state.selected.priority === 'URGENT' ? '加急' : '一般', night: this.night})
      if (this.state.selected.urgentReason) { serviceDetail({label: '加急原因', value: this.state.selected.urgentReason, night: this.night}) }
      serviceDetail({label: '联系电话', value: this.state.selected.contactPhone, night: this.night})
      serviceDetail({label: '联系时段', value: this.state.selected.contactTimeSlot, night: this.night})
      serviceDetail({label: '办理宿管', value: this.state.selected.handlerName || '等待接单', night: this.night})
      serviceDetail({label: '提交时间', value: dateText(this.state.selected.submittedAt), night: this.night})
      if (this.manager()) { this.Visit() }
      if (this.manager()) { TaskTransfer({repair: this.state.selected!, userId: this.user?.id || '', night: this.night, onUpdated: (repair: Repair) => this.host.openRepair(repair), onError: (error: Error) => this.host.fail(error)}) }
      RepairReminders({repair: this.state.selected, night: this.night})
      if (this.manager()) { ManagerAssist({orderId: this.state.selected.id, imageCount: this.state.selected.reportImages.length, aiConfigured: this.user?.aiConfigured !== false, night: this.night, onOpenRepair: (repair: Repair) => this.host.openRepair(repair), onUnauthorized: (error: Error) => this.host.fail(error)}) }
      serviceSection({title: '问题描述', night: this.night})
      Text(this.state.selected.description).fontSize(16).fontColor(this.ink()).lineHeight(27).width('100%').copyOption(CopyOptions.InApp)
      if (this.state.selected.reportImages.length) {
        serviceSection({title: '故障图片', night: this.night})
        ForEach(this.state.selected.reportImages, (asset: FileAsset) => { SecureImage({url: asset.url, thumbnailUrl:asset.thumbnailUrl, night: this.night}).margin({bottom: 10}) }, (asset: FileAsset) => asset.id)
      }
      if (this.state.selected.latestResult) {
        serviceSection({title: '处理结果', night: this.night})
        Text(this.state.selected.latestResult).fontSize(16).fontColor(this.ink()).lineHeight(27).width('100%')
      }
      if (this.state.selected.resultImages.length) {
        ForEach(this.state.selected.resultImages, (asset: FileAsset) => { SecureImage({url: asset.url, thumbnailUrl:asset.thumbnailUrl, night: this.night}).margin({bottom: 10, top: 10}) }, (asset: FileAsset) => asset.id)
      }
      serviceSection({title: '处理进度', night: this.night})
      ForEach(this.state.events, (event: RepairEvent) => {
        Row({space: 12}) {
          Text('●').fontSize(14).fontColor(this.accent()).margin({top: 5})
          Column({space: 6}) {
            Text(statusLabel(event.toStatus) + ' · ' + event.operatorName).fontSize(16).fontColor(this.ink()).width('100%')
            if (event.note) { Text(event.note).fontSize(14).fontColor(this.ink()).lineHeight(24).width('100%') }
            Text(dateText(event.createdAt)).fontSize(14).fontColor(this.muted()).width('100%')
          }.layoutWeight(1).alignItems(HorizontalAlign.Start)
        }.width('100%').alignItems(VerticalAlign.Top).padding({top: 8, bottom: 18})
      }, (event: RepairEvent) => event.id)
      if (!this.state.events.length && !this.state.detailLoading) { serviceEmpty({message: '暂无进度记录', night: this.night}) }
      ForEach(this.state.selected.allowedActions, (action: string) => {
        Button(action === 'rework' && this.manager() ? '撤回结果并返修' : actionLabel(action), {type: ButtonType.Normal}).id('repair-action-' + action)
          .width('100%').height(50).fontSize(16).fontColor(['reject', 'cancel'].includes(action) ? this.accent() : this.onPrimary())
          .backgroundColor(['reject', 'cancel'].includes(action) ? this.surface() : this.ink()).borderRadius(4)
          .enabled(!this.state.busy).onClick(() => this.controller.beginAction(action)).margin({top: 10})
      }, (action: string) => action)
    }.width('100%').alignItems(HorizontalAlign.Start)
    }
  }

  @Builder
  private ActionForm() {
    Column({space: 0}) {
      Text(this.state.selected?.title || '').fontSize(18).fontWeight(FontWeight.Medium).fontColor(this.ink()).width('100%').margin({bottom: 20})
      serviceField({label: this.state.action === 'finish' ? '处理结果 *' : this.state.action === 'notes' ? '进度说明 *' : '具体原因 *', value: this.state.actionNote, change: (v: string) => this.state.actionNote = v, placeholder: '记录现场情况，便于后续跟进', multiline: true, night: this.night, page: this.page})
      if (this.state.action === 'finish') {
        this.Uploads('RESULT')
        Text('提交后进入待确认，由报修学生确认是否解决。').fontSize(14).fontColor(this.muted()).lineHeight(23).margin({bottom: 20})
      }
      servicePrimary({label: this.state.action === 'finish' ? '提交完工结果' : '确认提交', click: () => this.controller.runAction(), night: this.night, page: this.page, busy: this.state.busy, uploading: this.state.uploading})
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
  build() {
    Column() {
      if (this.page === 'repair-create') { this.RepairCreate() } else if (this.page === 'detail') { this.RepairDetail() } else if (this.page === 'action') { this.ActionForm() } else { this.Repairs() }
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}
