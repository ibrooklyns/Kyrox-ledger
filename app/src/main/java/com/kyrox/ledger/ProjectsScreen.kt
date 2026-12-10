package com.kyrox.ledger

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class ProjectTask(var id: String, var title: String, val initialStatus: Int = 0, var accountId: Long? = null, var promptId: Long? = null, val children: MutableList<ProjectTask> = mutableListOf()) {
    // Backed by Compose state: any row, bar or percentage that reads it redraws the moment it changes.
    var status: Int by mutableIntStateOf(initialStatus)
}
internal data class ProjectData(var id: String, var title: String, var goal: String, var due: Long?, var accountIds: MutableList<Long>, var groupNames: MutableList<String>, var tasks: MutableList<ProjectTask>, var scope: String = "", var links: MutableList<Pair<String,String>> = mutableListOf(), var completed: Boolean = false)

private fun taskCount(tasks: List<ProjectTask>): Int = tasks.sumOf { 1 + taskCount(it.children) }
private fun taskDone(tasks: List<ProjectTask>): Int = tasks.sumOf { (if (it.status == 2) 1 else 0) + taskDone(it.children) }
internal fun taskJson(t: ProjectTask): JSONObject = JSONObject().put("id",t.id).put("title",t.title).put("status",t.status).put("account",t.accountId ?: JSONObject.NULL).put("promptId",t.promptId ?: JSONObject.NULL).put("children",JSONArray().apply { t.children.forEach { put(taskJson(it)) } })
internal fun readTask(o: JSONObject): ProjectTask = ProjectTask(o.optString("id"),o.optString("title"),o.optInt("status"),if(o.isNull("account")) null else o.optLong("account"), if(o.isNull("promptId")) null else o.optLong("promptId"), mutableListOf<ProjectTask>().apply { val a=o.optJSONArray("children") ?: JSONArray(); for(i in 0 until a.length()) add(readTask(a.getJSONObject(i))) })
private fun projectJson(p: ProjectData): JSONObject = JSONObject().put("id",p.id).put("title",p.title).put("goal",p.goal).put("due",p.due ?: JSONObject.NULL).put("accounts",JSONArray(p.accountIds)).put("groups",JSONArray(p.groupNames)).put("tasks",JSONArray().apply { p.tasks.forEach { put(taskJson(it)) } }).put("scope",p.scope).put("completed",p.completed).put("links",JSONArray().apply { p.links.forEach { put(JSONObject().put("title",it.first).put("value",it.second)) } })
private fun readProject(o: JSONObject) = ProjectData(o.optString("id"),o.optString("title"),o.optString("goal"),if(o.isNull("due")) null else o.optLong("due"),mutableListOf<Long>().apply { val a=o.optJSONArray("accounts")?:JSONArray(); for(i in 0 until a.length()) add(a.optLong(i)) },mutableListOf<String>().apply { val a=o.optJSONArray("groups")?:JSONArray(); for(i in 0 until a.length()) add(a.optString(i)) },mutableListOf<ProjectTask>().apply { val a=o.optJSONArray("tasks")?:JSONArray(); for(i in 0 until a.length()) add(readTask(a.getJSONObject(i))) },o.optString("scope"),mutableListOf<Pair<String,String>>().apply { val a=o.optJSONArray("links")?:JSONArray(); for(i in 0 until a.length()) add(a.getJSONObject(i).optString("title") to a.getJSONObject(i).optString("value")) },o.optBoolean("completed"))

@Composable
fun ProjectsScreen(accounts: List<Account>, groups: List<GroupInfo>, demoMode: Boolean) {
    val context = LocalContext.current
    val repo = remember(demoMode) { LedgerRepository.active(context) }
    var projects by remember(repo) { mutableStateOf(runCatching { repo.projectsJson().let { raw-> mutableListOf<ProjectData>().apply { if(raw.isNotBlank()) { val a=JSONArray(raw); for(i in 0 until a.length()) add(readProject(a.getJSONObject(i))) } } } }.getOrElse { mutableListOf() }) }
    var refresh by remember { mutableIntStateOf(0) }
    var showCreate by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ProjectData?>(null) }
    var editorTask by remember { mutableStateOf<Pair<ProjectData,ProjectTask>?>(null) }
    var noteProject by remember { mutableStateOf<ProjectData?>(null) }
    var linkProject by remember { mutableStateOf<ProjectData?>(null) }
    fun persist() { repo.saveProjectsJson(JSONArray().apply { projects.forEach { put(projectJson(it)) } }.toString()); projects = projects.toMutableList() }
    fun save() { persist(); refresh++ }
    LaunchedEffect(repo, refresh) {
        val raw=repo.projectsJson()
        if(raw.isNotBlank()) { val a=JSONArray(raw); projects=mutableListOf<ProjectData>().apply { for(i in 0 until a.length()) add(readProject(a.getJSONObject(i))) } }
        else if(demoMode && !Prefs(context).demoEmpty) {
            val roots=mutableListOf(ProjectTask("a","Plan and scope",2,children= mutableListOf(ProjectTask("b","Design screens",2,children= mutableListOf(ProjectTask("c","Build Ledger tab",1),ProjectTask("d","Build Projects tab",1),ProjectTask("e","Store assets",0))),ProjectTask("f","Test and release",0,children= mutableListOf(ProjectTask("i","Verify account flows",2),ProjectTask("j","Polish onboarding",2),ProjectTask("k","Check themes",2),ProjectTask("l","Prepare listing",2),ProjectTask("m","Run release checks",2),ProjectTask("n","Publish build",0))))))
            projects= mutableListOf(ProjectData("demo1","Kyrox Ledger launch","Publish a stable v1 with icon, theme polish and store listing.",System.currentTimeMillis()+12L*86400000,accounts.take(3).map{it.id}.toMutableList(),groups.take(1).map{it.name}.toMutableList(),roots),ProjectData("demo2","Ethiopian demo names","Prepare the Ethiopian demo name set.",System.currentTimeMillis()+8L*86400000,accounts.take(1).map{it.id}.toMutableList(),mutableListOf(), mutableListOf(ProjectTask("g","Prepare names",2),ProjectTask("g2","Review spelling",0),ProjectTask("g3","Check duplicates",0),ProjectTask("g4","Approve list",0),ProjectTask("g5","Export names",0))),ProjectData("demo3","Ledger doc maker","Finish the Ledger documentation workflow.",null,accounts.take(2).map{it.id}.toMutableList(),mutableListOf(), mutableListOf<ProjectTask>().apply { add(ProjectTask("h0","Draft documentation",2)); for(i in 1..19) add(ProjectTask("h$i","Documentation item $i",0)) }),
                ProjectData("demo4","Spring launch campaign","Plan and ship the spring campaign across email, social and the landing page.",System.currentTimeMillis()+21L*86400000,accounts.drop(1).take(3).map{it.id}.toMutableList(),groups.drop(1).take(1).map{it.name}.toMutableList(),
                    mutableListOf(
                        ProjectTask("s1","Strategy",2,accountId=accounts.getOrNull(1)?.id,children=mutableListOf(ProjectTask("s1a","Define audience",2),ProjectTask("s1b","Pick campaign theme",2),ProjectTask("s1c","Set budget and goals",2))),
                        ProjectTask("s2","Content",1,accountId=accounts.getOrNull(2)?.id,children=mutableListOf(ProjectTask("s2a","Write email series",2),ProjectTask("s2b","Draft social posts",1),ProjectTask("s2c","Landing page copy",1),ProjectTask("s2d","Review and approve",0))),
                        ProjectTask("s3","Launch",0,children=mutableListOf(ProjectTask("s3a","Schedule emails",0),ProjectTask("s3b","Publish landing page",0),ProjectTask("s3c","Measure first week",0))))),
                ProjectData("demo5","Customer support playbook","Collect the common questions and write ready-to-use answers for the team.",System.currentTimeMillis()+5L*86400000,accounts.take(2).map{it.id}.toMutableList(),mutableListOf(),
                    mutableListOf(
                        ProjectTask("p1","Gather top 20 questions",2,accountId=accounts.getOrNull(0)?.id),
                        ProjectTask("p2","Write answer templates",2),
                        ProjectTask("p3","Add escalation rules",1),
                        ProjectTask("p4","Test with real tickets",0),
                        ProjectTask("p5","Publish to the team",0))))
            save()
        } else projects= mutableListOf()
    }
    // Projects stay exactly where they were created. Completing one does not move it.
    val sorted = projects.toList()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val subtitle = when { sorted.isEmpty() -> "Plan work across your accounts"; sorted.size == 1 -> "1 project"; else -> "${sorted.size} projects" }
    Column(Modifier.fillMaxSize().background(LocalPalette.current.bg).verticalScroll(rememberScrollState()).padding(start=14.dp,end=14.dp,top=topInset+6.dp,bottom=bottomInset+76.dp)) {
        Row(Modifier.fillMaxWidth().padding(top=4.dp,bottom=14.dp),verticalAlignment=Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("Projects",fontSize=28.sp,fontWeight=FontWeight.Bold,letterSpacing=(-0.5).sp,color=LocalPalette.current.text)
                Text(subtitle,fontSize=12.sp,color=LocalPalette.current.sub,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            if(sorted.isNotEmpty()) RoundIconButton({ editing=null; showCreate=true },description="New project",hit=48.dp,modifier=Modifier.offset(x=6.dp)) { Icon(Icons.Outlined.Add,null,tint=packAccent(LocalPalette.current),modifier=Modifier.size(20.dp)) }
        }
        if(sorted.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(vertical=48.dp,horizontal=24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Text("No projects yet",fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=LocalPalette.current.text)
                Text("Create a project to organize work, tasks and the accounts involved.",fontSize=13.sp,color=LocalPalette.current.sub,modifier=Modifier.padding(top=4.dp), textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(16.dp)); FilledButton("Create project",{showCreate=true},Modifier.width(180.dp))
            }
        }
        sorted.forEachIndexed { index,p -> ProjectCard(p,accounts,defaultExpanded=true,onChange={ save() },onTaskOpen={ task -> TaskLaunchPadHost.request=TaskLaunchPadRequest(p,task){ persist() } },onEdit={ editing=p;showCreate=true },onNote={noteProject=p},onLink={linkProject=p}) ; if(index!=sorted.lastIndex) Spacer(Modifier.height(10.dp)) }
        if(sorted.isNotEmpty()) ProjectsLegend(hasTasks=sorted.any{taskCount(it.tasks)>0})
        Spacer(Modifier.height(24.dp))
    }
    // The editor is hosted in the overlay layer (see OverlayLayer) so the page behind it is blurred like for every other sheet.
    LaunchedEffect(showCreate) {
        if(showCreate) ProjectEditorHost.request=ProjectEditorRequest(
            project=editing,
            onSave={p-> if(editing==null) projects.add(p) else { val i=projects.indexOfFirst{it.id==p.id};if(i>=0)projects[i]=p };save() },
            onDelete={ editing?.id?.let{ id-> projects.removeAll{ it.id==id }; save() } },
            onDismiss={ showCreate=false;editing=null }
        )
    }
    noteProject?.let { p -> TextEditorDialog("Scope.md",p.scope,{p.scope=it;save();noteProject=null},{noteProject=null}) }
    linkProject?.let { p -> LinkEditorDialog(onDismiss={linkProject=null},onSave={title,value->p.links.add(title to value);save();linkProject=null}) }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ProjectCard(p: ProjectData,accounts:List<Account>,defaultExpanded:Boolean,onChange:()->Unit,onTaskOpen:(ProjectTask)->Unit,onEdit:()->Unit,onNote:()->Unit,onLink:()->Unit) {
    val palette=LocalPalette.current
    val haptic=rememberHaptic()
    var expanded by rememberSaveable(p.id) { mutableStateOf(defaultExpanded) }
    var menuTask by remember { mutableStateOf<ProjectTask?>(null) }
    var showAddTask by remember(p.id) { mutableStateOf(false) }
    var linkToDelete by remember(p.id) { mutableStateOf<Pair<String,String>?>(null) }
    val uriHandler=LocalUriHandler.current
    val total=taskCount(p.tasks); val done=taskDone(p.tasks); val progress=if(p.completed)1f else if(total==0)0f else done.toFloat()/total
    val animated by animateFloatAsState(progress, tween(300), label="projectProgress")
    val days=p.due?.let { kotlin.math.ceil((it-System.currentTimeMillis()).toDouble()/86400000.0).toInt() }
    Column(Modifier.fillMaxWidth().cardSurface(AppCardShape)) {
        Column(Modifier.fillMaxWidth().pressable { haptic(Haptic.SELECT); expanded=!expanded }.padding(horizontal=14.dp,vertical=12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(p.title,fontSize=15.sp,fontWeight=FontWeight.Medium,color=palette.text,modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                Text("${(progress*100).toInt()}%",fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=if(p.completed) palette.green else if(days!=null&&days<0) palette.orange else palette.accent,modifier=Modifier.padding(start=8.dp,end=6.dp))
                Icon(Icons.Outlined.ExpandMore,null,tint=palette.faint,modifier=Modifier.size(20.dp).rotate(if(expanded)180f else 0f))
            }
            if(p.goal.isNotBlank()) Text(p.goal,fontSize=12.sp,color=palette.faint,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=2.dp))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment=Alignment.CenterVertically) {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.weight(1f)) {
                    Chip(if(p.due==null) "No due date" else SimpleDateFormat("MMM d",Locale.getDefault()).format(Date(p.due!!)),icon=p.due!=null)
                    if(p.completed) Chip("Completed",color=palette.green) else if(days!=null) Chip(if(days<0) (if(days==-1) "1 day overdue" else "${-days} days overdue") else (if(days==1) "1 day left" else "$days days left"),color=when { days<0->palette.red;days<3->palette.orange;else->palette.sub })
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    // Overlap the avatars with a negative gap. (Negative padding crashes Compose; a negative spacedBy does not.)
                    Row(horizontalArrangement=Arrangement.spacedBy((-6).dp),verticalAlignment=Alignment.CenterVertically) {
                        p.accountIds.take(3).forEach { id -> accounts.firstOrNull{it.id==id}?.let { Box(Modifier.size(22.dp).clip(CircleShape).background(palette.level1).padding(2.dp)) { Avatar(it.photo,18.dp,it.email.ifBlank{it.name}) } } }
                    }
                    if(p.accountIds.size>3) Text("+${p.accountIds.size-3}",fontSize=11.sp,color=palette.sub,modifier=Modifier.padding(start=3.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(palette.insetSurface)) { Box(Modifier.fillMaxWidth(animated).fillMaxHeight().clip(CircleShape).background(if(p.completed) palette.green else if(days!=null&&days<0) palette.orange else palette.accent)) }
            Row(Modifier.fillMaxWidth().padding(top=4.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(if(p.completed&&total==0) "Completed" else "$done of $total tasks",fontSize=12.sp,color=palette.faint)
                Text("${(progress*100).toInt()}%",fontSize=12.sp,color=palette.faint)
            }
        }
        if(expanded) Column(Modifier.fillMaxWidth().padding(start=14.dp,end=14.dp,bottom=14.dp)) {
            SectionDivider(0.dp)
            SectionLabel("GOAL")
            Text(p.goal.ifBlank { "No goal added." },fontSize=13.sp,color=palette.task)
            SectionDivider()
            SectionLabel("TASKS")
            if(p.tasks.isEmpty()) Text("No tasks yet. Add the first one to start tracking progress.",fontSize=12.sp,color=palette.faint,modifier=Modifier.padding(bottom=6.dp))
            p.tasks.forEach { TaskTree(it,accounts,0,onChange,{menuTask=it},{onTaskOpen(it)}) }
            Spacer(Modifier.height(6.dp))
            ActionNode("Add task",Icons.Outlined.Add,Modifier.fillMaxWidth()) { showAddTask=true }
            SectionDivider()
            SectionLabel("ACCOUNTS INVOLVED")
            if(p.accountIds.none{id->accounts.any{it.id==id}} && p.groupNames.isEmpty()) Text("No accounts selected.",fontSize=12.sp,color=palette.faint)
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                p.accountIds.mapNotNull{id->accounts.firstOrNull{it.id==id}}.forEach { AccountChip(it) }
                p.groupNames.forEach { Text("Group: $it",fontSize=11.sp,color=palette.sub,modifier=Modifier.clip(AppPillShape).background(palette.insetSurface).hairlineBorder(AppPillShape).padding(horizontal=8.dp,vertical=5.dp)) }
            }
            SectionDivider()
            SectionLabel("SCOPE AND DOCUMENTS")
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                ActionNode("Scope.md",Icons.Outlined.Description,Modifier.weight(1f),onNote)
                ActionNode("Link or note",Icons.Outlined.Link,Modifier.weight(1f),onLink)
            }
            Text("Optional. Notes and links need no storage access.",fontSize=12.sp,color=palette.faint,modifier=Modifier.padding(top=6.dp))
            p.links.toList().forEach { link->
                val (title,value)=link
                val url=value.trim().let { v-> if(v.startsWith("http://")||v.startsWith("https://")) v else if(!v.contains(' ')&&v.contains('.')&&!v.contains('\n')) "https://$v" else null }
                Text("$title · $value",fontSize=12.sp,color=if(url!=null) palette.accent else palette.sub,maxLines=3,overflow=TextOverflow.Ellipsis,
                    modifier=Modifier.fillMaxWidth().padding(top=5.dp).combinedClickable(
                        onClick={ haptic(Haptic.SELECT); if(url!=null) runCatching { uriHandler.openUri(url) } },
                        onLongClick={ haptic(Haptic.CONFIRM); linkToDelete=link }
                    ))
            }
            if(p.links.isNotEmpty()) Text("Tap a link to open it. Press and hold to remove it.",fontSize=11.sp,color=palette.faint,modifier=Modifier.padding(top=4.dp))
            SectionDivider()
            Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.End) {
                Text("Edit project",fontSize=12.sp,color=palette.accent,modifier=Modifier.pressable { haptic(Haptic.SELECT); onEdit() }.padding(6.dp))
                Text(if(p.completed) "Reopen" else "Mark complete",fontSize=12.sp,color=if(p.completed) palette.sub else palette.green,modifier=Modifier.pressable { haptic(Haptic.CONFIRM); if(p.completed) p.completed=false else { fun all(l: MutableList<ProjectTask>) { l.forEach { it.status=2; all(it.children) } }; all(p.tasks); p.completed=true }; onChange() }.padding(6.dp))
            }
        }
    }
    if(showAddTask) AddTaskDialog(onDismiss={showAddTask=false},onAdd={ name-> p.tasks.add(ProjectTask(System.nanoTime().toString(),name)); showAddTask=false; onChange() })
    linkToDelete?.let { l-> ConfirmDialog(title="Remove link?",message="Remove \"${l.first}\" from this project?",confirmLabel="Remove",onConfirm={ p.links.remove(l); linkToDelete=null; onChange() },onDismiss={ linkToDelete=null }) }
    menuTask?.let { t -> TaskActionsDialog(t,accounts,onDismiss={menuTask=null},onChanged={onChange();menuTask=null},onMove={dir->
        fun parentOf(list: MutableList<ProjectTask>, target: ProjectTask): MutableList<ProjectTask>? { if(list.any{it===target}) return list; list.forEach { c-> parentOf(c.children,target)?.let { return it } }; return null }
        parentOf(p.tasks,t)?.let { l-> val i=l.indexOfFirst{it===t}; val j=i+dir; if(i>=0&&j in l.indices) { val x=l[i]; l[i]=l[j]; l[j]=x } }
        onChange(); menuTask=null
    },onDelete={target ->
        fun remove(list: MutableList<ProjectTask>): Boolean { val it=list.iterator(); while(it.hasNext()) { val item=it.next(); if(item===target) { it.remove(); return true }; if(remove(item.children)) return true }; return false }
        remove(p.tasks); onChange(); menuTask=null
    },onLinkPrompt={ onTaskOpen(t); menuTask=null }) }
}

/** Overall opacity of the badge legend at the bottom of the Projects tab (same as the Accounts legend). */
private const val ProjectsLegendDim = 0.7f

/**
 * Bottom of the Projects list: what the badges on the project cards mean. Same look as the legend at the bottom of
 * the Accounts tab: faint hairline, small title, 11sp rows with a 40dp icon slot, a note line, and the whole block
 * dimmed to 70%.
 */
@Composable
private fun ProjectsLegend(hasTasks: Boolean) {
    val p = LocalPalette.current
    val base = if (p.dark) Color.White else Color.Black
    val titleColor = base.copy(alpha = 0.45f)
    val bodyColor = base.copy(alpha = 0.5f)
    val noteColor = base.copy(alpha = 0.4f)
    @Composable
    fun Row3(icon: @Composable () -> Unit, text: String, slotHeight: Dp = 24.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.width(40.dp).height(slotHeight).wrapContentHeight(Alignment.Top, unbounded = true),
                horizontalAlignment = Alignment.CenterHorizontally
            ) { icon() }
            Spacer(Modifier.width(10.dp))
            Text(text, color = bodyColor, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f))
        }
    }
    @Composable
    fun Dot(color: Color) { Box(Modifier.padding(top = 7.dp).size(10.dp).clip(CircleShape).background(color)) }
    @Composable
    fun Swatch(color: Color) {
        Box(Modifier.padding(top = 6.dp).width(28.dp).height(12.dp).clip(AppPillShape).background(color.copy(alpha = 0.22f)).hairlineBorder(AppPillShape, color.copy(alpha = 0.6f)))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 20.dp)
            // Slightly dimmed as a whole (icons and text): the legend is a notice, not primary information.
            .alpha(ProjectsLegendDim)
            .semantics(mergeDescendants = true) { }
    ) {
        // Faint hairline between the last card and the legend.
        Box(Modifier.fillMaxWidth().height(1.dp).background(base.copy(alpha = 0.1f)))
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Project badges", color = titleColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            if (hasTasks) {
                Row3({ Dot(p.green) }, "Done. This task is finished.")
                Row3({ Dot(p.accent) }, "In progress. Someone is working on this task now.")
                Row3({ Dot(p.faint.copy(alpha = 0.68f)) }, "To do. This task hasn't started yet.")
            }
            Row3({ Swatch(p.orange) }, "Due soon. Less than 3 days left before the due date.")
            Row3({ Swatch(p.red) }, "Overdue. The due date has passed.")
            Row3({ Swatch(p.sub) }, "Days left. A due date is set and there is still time.")
            Row3(
                {
                    Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy((-6).dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(18.dp).clip(CircleShape).background(base.copy(alpha = 0.35f)))
                        Box(Modifier.size(18.dp).clip(CircleShape).background(base.copy(alpha = 0.55f)))
                    }
                },
                "Accounts. The photos show who is on the project. +2 means two more."
            )
            Row3({ Box(Modifier.padding(top = 9.dp).width(28.dp).height(6.dp).clip(CircleShape).background(p.orange)) }, "Late. The progress bar turns orange when the due date has passed.")
            Text(
                if (hasTasks) "Tap a task to change its status. Press and hold it for more options."
                else "Open a project and tap Add task to start tracking progress.",
                color = noteColor, fontSize = 11.sp
            )
        }
    }
}

/** Thin hairline between two sections of the expanded project card; [top] is the space above it (the label below adds 14dp). */
@Composable private fun SectionDivider(top: androidx.compose.ui.unit.Dp = 14.dp) { Box(Modifier.fillMaxWidth().padding(top=top).height(HairlineWidth).background(LocalPalette.current.hairline)) }
@Composable private fun SectionLabel(s:String) { Text(s,fontSize=11.sp,color=LocalPalette.current.faint,letterSpacing=0.3.sp,modifier=Modifier.padding(top=14.dp,bottom=6.dp)) }
@Composable private fun Chip(s:String,icon:Boolean=false,color:Color=LocalPalette.current.sub) { Row(Modifier.clip(AppPillShape).background(LocalPalette.current.insetSurface).hairlineBorder(AppPillShape).padding(horizontal=8.dp,vertical=2.dp),verticalAlignment=Alignment.CenterVertically) { if(icon) Icon(Icons.Outlined.CalendarToday,null,tint=color,modifier=Modifier.size(12.dp).padding(end=2.dp)); Text(s,fontSize=11.sp,color=color) } }
@Composable private fun AccountChip(a:Account) { Row(Modifier.clip(AppPillShape).background(LocalPalette.current.insetSurface).hairlineBorder(AppPillShape).padding(horizontal=8.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) { Box(Modifier.size(8.dp).clip(CircleShape).background(a.provider.brand));Text(a.name,fontSize=11.sp,color=LocalPalette.current.sub) } }
@Composable private fun ActionNode(label:String,icon: androidx.compose.ui.graphics.vector.ImageVector,modifier:Modifier=Modifier,onClick:()->Unit) { val haptic=rememberHaptic(); Row(modifier.height(42.dp).clip(AppCardShape).background(LocalPalette.current.insetSurface).hairlineBorder(AppCardShape).pressable { haptic(Haptic.SELECT); onClick() }.padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) { Icon(icon,null,tint=LocalPalette.current.sub,modifier=Modifier.size(17.dp));Text(label,fontSize=13.sp,color=LocalPalette.current.text,maxLines=1) } }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable private fun TaskTree(t:ProjectTask,accounts:List<Account>,depth:Int,onChange:()->Unit,onLong:()->Unit,onOpen:()->Unit) {
    val p=LocalPalette.current
    val haptic=rememberHaptic()
    val status = t.status
    Column(Modifier.padding(start=(depth*14).dp)) {
        Row(Modifier.fillMaxWidth().drawBehind { if(depth>0) drawLine(p.faint.copy(alpha=0.38f), Offset((-14).dp.toPx(),size.height/2), Offset(0f,size.height/2), 1.5.dp.toPx()) }.padding(top=3.dp,bottom=3.dp).clip(AppCardShape).background(p.insetSurface).hairlineBorder(AppCardShape).combinedClickable(onClick={},onLongClick={haptic(Haptic.CONFIRM);onLong()}).alpha(if(status==0)0.75f else 1f).padding(start=4.dp,end=10.dp,top=1.dp,bottom=1.dp),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).pressable { haptic(Haptic.SELECT); t.status=(t.status+1)%3;onChange() },contentAlignment=Alignment.Center) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(when(status){2->p.green;1->p.accent;else->p.faint.copy(alpha=0.68f)}))
            }
            Text(t.title,fontSize=13.sp,color=p.task,modifier=Modifier.weight(1f).padding(start=2.dp).pressable { haptic(Haptic.SELECT); onOpen() },maxLines=1,overflow=TextOverflow.Ellipsis)
            val a=accounts.firstOrNull{it.id==t.accountId}
            if(a!=null) Avatar(a.photo,18.dp,a.email.ifBlank{a.name}) else Text(when(status){2->"done";1->"in progress";else->"to do"},fontSize=12.sp,color=if(status==2) p.green else if(status==1) p.accent else p.faint,modifier=Modifier.pressable { haptic(Haptic.SELECT); t.status=(t.status+1)%3;onChange() }.padding(horizontal=8.dp,vertical=8.dp))
        }
        if(t.children.isNotEmpty()) Column(Modifier.padding(start=14.dp).drawBehind { drawLine(p.faint.copy(alpha=0.38f), Offset(0f,0f), Offset(0f,size.height), 1.5.dp.toPx()) }) { t.children.forEach { TaskTree(it,accounts,depth+1,onChange,onLong,onOpen) } }
    }
}

@Composable private fun TaskActionsDialog(task:ProjectTask,accounts:List<Account>,onDismiss:()->Unit,onChanged:()->Unit,onMove:(Int)->Unit,onDelete:(ProjectTask)->Unit,onLinkPrompt:()->Unit = {}) {
    var title by remember(task.id) { mutableStateOf(task.title) }
    var child by remember(task.id) { mutableStateOf("") }
    var confirmDelete by remember(task.id) { mutableStateOf(false) }
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete task?",
            message = if (task.children.isEmpty()) "Delete this task?" else "This task has ${task.children.size} child tasks. Delete the entire branch?",
            confirmLabel = "Delete",
            onConfirm = { onDelete(task) },
            onDismiss = { confirmDelete = false }
        )
    } else {
        GlassDialogShell(onDismissRequest = onDismiss, width = 340.dp) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Task actions", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                RowField("Title", title, { title = it }, "Task title", last = true)
                Text("Link prompt", color = p.accent, modifier = Modifier.fillMaxWidth().pressable { onLinkPrompt() }.padding(vertical=8.dp))
                Text("Assign account", color = p.sub, fontSize = 12.sp)
                Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                    accounts.forEach { a ->
                        PartChip(a.name, task.accountId == a.id, Modifier.fillMaxWidth().padding(vertical = 3.dp), role = Role.RadioButton, onDescription = "Selected", offDescription = "Not selected") { haptic(Haptic.SELECT); task.accountId = a.id; onChanged() }
                    }
                    Text("Unassign", color = p.sub, modifier = Modifier.pressable { haptic(Haptic.SELECT); task.accountId = null; onChanged() }.padding(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TintButton("Move up", { onMove(-1) }, Modifier.weight(1f))
                    TintButton("Move down", { onMove(1) }, Modifier.weight(1f))
                }
                RowField("Add child", child, { child = it }, "Child task", last = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledButton("Add child", { if (child.isNotBlank()) { task.children.add(ProjectTask(System.nanoTime().toString(), child.trim())); onChanged() } }, Modifier.weight(1f), enabled = child.isNotBlank())
                    FilledButton("Delete", { confirmDelete = true }, Modifier.weight(1f), color = p.red)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TintButton("Cancel", onDismiss, Modifier.weight(1f))
                    FilledButton("Save", { task.title = title.trim().ifBlank { task.title }; onChanged() }, Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable internal fun ProjectEditorDialog(project:ProjectData?,accounts:List<Account>,groups:List<GroupInfo>,onDismiss:()->Unit,onSave:(ProjectData)->Unit,onDelete:()->Unit={}) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        var title by remember(project?.id) { mutableStateOf(project?.title?:"") }
        var goal by remember(project?.id) { mutableStateOf(project?.goal?:"") }
        val selected= remember(project?.id) { mutableStateListOf<Long>().apply { addAll(project?.accountIds?: emptyList()) } }
        val selectedGroups= remember(project?.id) { mutableStateListOf<String>().apply { addAll(project?.groupNames?: emptyList()) } }
        var due by remember(project?.id) { mutableStateOf(project?.due) }
        var taskText by remember(project?.id) { mutableStateOf("") }
        var open by remember { mutableStateOf<String?>(null) }
        var showDue by remember { mutableStateOf(false) }
        var confirmDelete by remember { mutableStateOf(false) }
        var showPicker by remember { mutableStateOf(false) }
        val haptic=rememberHaptic()
        val fmt=remember { SimpleDateFormat("MMM d, yyyy",Locale.getDefault()) }
        fun toggle(key:String) { open=if(open==key) null else key }
        fun rot(key:String)=if(open==key) -90f else 90f
            val newTasks=taskText.lines().map{it.trim()}.filter{it.isNotEmpty()}
        val valid=title.isNotBlank()
        val picked=selected.size+selectedGroups.size

        SheetHeader(if(project==null) "New project" else "Edit project", onCancel=close)

        Column(Modifier.weight(1f, fill=false).verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(top=6.dp, bottom=12.dp)) {
            Column(Modifier.fillMaxWidth().cardSurface(FormCardShape)) {
                RowField("Name",title,{title=it},"e.g. Website redesign",capitalization=androidx.compose.ui.text.input.KeyboardCapitalization.Sentences)
                CardDivider()
                TapRow("Goal",if(goal.isBlank()) "Add" else goal.lines().first(),rot("goal"),onClick={ toggle("goal") })
                if(open=="goal") Box(Modifier.padding(start=4.dp,end=4.dp,bottom=8.dp)) { NoteRow(goal,{goal=it},"What should this project achieve?",minLines=2) }
                CardDivider()
                TapRow("Due date",due?.let{fmt.format(Date(it))}?:"None",90f,onClick={ haptic(Haptic.SELECT); showDue=true })
                if(due!=null) Text("Clear due date",color=LocalPalette.current.sub,fontSize=13.sp,modifier=Modifier.fillMaxWidth().pressable { haptic(Haptic.SELECT); due=null }.padding(start=16.dp,end=16.dp,top=2.dp,bottom=12.dp))
                CardDivider()
                TapRow("Accounts",if(picked==0) "None" else "$picked selected",90f,onClick={ haptic(Haptic.SELECT); showPicker=true })
                if(picked>0) {
                    val names=(selected.mapNotNull{ id-> accounts.firstOrNull{it.id==id}?.name }+selectedGroups).let { l-> if(l.size>3) l.take(3).joinToString(", ")+" +${l.size-3}" else l.joinToString(", ") }
                    Text(names,color=LocalPalette.current.faint,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.fillMaxWidth().padding(start=16.dp,end=16.dp,bottom=12.dp))
                }
                if(project==null) {
                    CardDivider()
                    TapRow("Tasks",if(newTasks.isEmpty()) "Add later" else "${newTasks.size} ${if(newTasks.size==1) "task" else "tasks"}",rot("tasks"),onClick={ toggle("tasks") })
                    if(open=="tasks") Box(Modifier.padding(start=4.dp,end=4.dp,bottom=8.dp)) { NoteRow(taskText,{taskText=it},"One task per line",minLines=4) }
                }
            }
            if(project!=null) Text("Delete project",color=LocalPalette.current.red,fontSize=14.sp,fontWeight=FontWeight.Medium,modifier=Modifier.fillMaxWidth().pressable { haptic(Haptic.CONFIRM); confirmDelete=true }.padding(vertical=16.dp),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        }

        if(confirmDelete) ConfirmDialog(title="Delete project?",message="\"${project?.title.orEmpty()}\" and all its tasks will be deleted.",confirmLabel="Delete",onConfirm={ confirmDelete=false; onDelete(); close() },onDismiss={ confirmDelete=false })

        PinnedAction(
            text=if(project==null) "Create project" else "Save",
            onClick={
                val tasks= project?.tasks ?: newTasks.mapIndexed { i,t-> ProjectTask("${System.nanoTime()}_$i",t) }.toMutableList()
                onSave(ProjectData(project?.id?:System.nanoTime().toString(),title.trim(),goal.trim(),due,selected.toMutableList(),selectedGroups.toMutableList(),tasks,project?.scope?:"",project?.links?:mutableListOf(),project?.completed?:false))
                close()
            },
            enabled=valid,
            hint=if(valid) null else "Enter a project name to continue"
        )

        if(showPicker) AccountsPickerDialog(accounts,groups,selected,selectedGroups) { showPicker=false }
        // Inside the sheet so its window is created later and sits on top of it.
        if(showDue) GlassDatePickerDialog(initialMillis=due, onDismiss={ showDue=false }, onConfirm={ due=it; showDue=false })
    }
}

@Composable private fun CheckRow(label:String,checked:Boolean,onChange:(Boolean)->Unit) {
    val haptic=rememberHaptic()
    PartChip(label,checked,Modifier.fillMaxWidth().padding(horizontal=16.dp),onDescription="Selected",offDescription="Not selected") { haptic(Haptic.SELECT); onChange(it) }
}

@Composable private fun TextEditorDialog(title:String,value:String,onSave:(String)->Unit,onDismiss:()->Unit) {
    var text by remember(title) { mutableStateOf(value) }; val p=LocalPalette.current
    GlassDialogShell(onDismissRequest=onDismiss,width=340.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(title,color=p.text,fontSize=17.sp,fontWeight=FontWeight.SemiBold)
            NoteRow(text,{text=it},"Write notes…",minLines=7)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                TintButton("Cancel",onDismiss,Modifier.weight(1f))
                FilledButton("Save",{onSave(text)},Modifier.weight(1f))
            }
        }
    }
}

@Composable private fun LinkEditorDialog(onDismiss:()->Unit,onSave:(String,String)->Unit) {
    var title by remember { mutableStateOf("") }; var value by remember { mutableStateOf("") }; val p=LocalPalette.current
    GlassDialogShell(onDismissRequest=onDismiss,width=340.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Link or note",color=p.text,fontSize=17.sp,fontWeight=FontWeight.SemiBold)
            RowField("Title",title,{title=it},"Title")
            NoteRow(value,{value=it},"URL or text",minLines=3)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                TintButton("Cancel",onDismiss,Modifier.weight(1f))
                FilledButton("Add",{onSave(title,value)},Modifier.weight(1f),enabled=title.isNotBlank()&&value.isNotBlank())
            }
        }
    }
}

@Composable private fun AddTaskDialog(onDismiss:()->Unit,onAdd:(String)->Unit) {
    var name by remember { mutableStateOf("") }; val p=LocalPalette.current
    GlassDialogShell(onDismissRequest=onDismiss,width=340.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("New task",color=p.text,fontSize=17.sp,fontWeight=FontWeight.SemiBold)
            RowField("Title",name,{name=it},"Task title",last=true)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                TintButton("Cancel",onDismiss,Modifier.weight(1f))
                FilledButton("Add",{ if(name.isNotBlank()) onAdd(name.trim()) },Modifier.weight(1f),enabled=name.isNotBlank())
            }
        }
    }
}

internal class ProjectEditorRequest(val project: ProjectData?, val onSave: (ProjectData) -> Unit, val onDismiss: () -> Unit, val onDelete: () -> Unit = {})

/** Lets the Projects tab ask the overlay layer to show its editor sheet. */
internal object ProjectEditorHost {
    var request by mutableStateOf<ProjectEditorRequest?>(null)
}

@Composable private fun AccountsPickerDialog(accounts:List<Account>,groups:List<GroupInfo>,selected:androidx.compose.runtime.snapshots.SnapshotStateList<Long>,selectedGroups:androidx.compose.runtime.snapshots.SnapshotStateList<String>,onDismiss:()->Unit) {
    val p=LocalPalette.current; val haptic=rememberHaptic()
    var query by remember { mutableStateOf("") }
    val q=query.trim().lowercase()
    val acc=accounts.filter { q.isEmpty()||it.name.lowercase().contains(q)||it.email.lowercase().contains(q)||it.provider.label.lowercase().contains(q) }
    val grp=groups.filter { q.isEmpty()||it.name.lowercase().contains(q) }
    val count=selected.size+selectedGroups.size
    GlassDialogShell(onDismissRequest=onDismiss,width=340.dp) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(start=4.dp,end=4.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("Accounts",color=p.text,fontSize=17.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
                Text(if(count==0) "None selected" else "$count selected",color=p.faint,fontSize=12.sp)
            }
            if(accounts.size+groups.size>6) {
                Box(Modifier.fillMaxWidth().clip(AppCardShape).background(p.level1).padding(horizontal=12.dp,vertical=11.dp)) {
                    androidx.compose.foundation.text.BasicTextField(
                        value=query,onValueChange={ query=it },singleLine=true,
                        textStyle=androidx.compose.ui.text.TextStyle(color=p.text,fontSize=14.sp),
                        cursorBrush=androidx.compose.ui.graphics.SolidColor(p.accent),modifier=Modifier.fillMaxWidth(),
                        decorationBox={ inner-> Box { if(query.isEmpty()) Text("Search name, email or service",color=p.faint,fontSize=14.sp); inner() } }
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState())) {
                if(accounts.isEmpty()&&groups.isEmpty()) Text("No accounts yet. Add one in the Accounts tab.",color=p.faint,fontSize=13.sp,modifier=Modifier.padding(4.dp))
                if(q.isNotEmpty()&&acc.isEmpty()&&grp.isEmpty()) Text("No matches",color=p.faint,fontSize=13.sp,modifier=Modifier.padding(4.dp))
                if(grp.isNotEmpty()) {
                    Text("GROUPS",color=p.faint,fontSize=11.sp,modifier=Modifier.padding(start=6.dp,top=4.dp,bottom=2.dp))
                    grp.forEach { g-> PickerRow(g.name,"",null,g.name in selectedGroups) { haptic(Haptic.SELECT); if(g.name in selectedGroups) selectedGroups.remove(g.name) else selectedGroups.add(g.name) } }
                }
                if(acc.isNotEmpty()) {
                    Text("ACCOUNTS",color=p.faint,fontSize=11.sp,modifier=Modifier.padding(start=6.dp,top=8.dp,bottom=2.dp))
                    acc.forEach { a-> PickerRow(a.name,a.email,a,a.id in selected) { haptic(Haptic.SELECT); if(a.id in selected) selected.remove(a.id) else selected.add(a.id) } }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(count>0) TintButton("Clear",{ selected.clear(); selectedGroups.clear() },Modifier.weight(1f))
                FilledButton("Done",onDismiss,Modifier.weight(1f))
            }
        }
    }
}

@Composable private fun PickerRow(title:String,subtitle:String,account:Account?,checked:Boolean,onClick:()->Unit) {
    val p=LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(AppCardShape).pressable { onClick() }.padding(horizontal=6.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
        if(account!=null) Avatar(account.photo,32.dp,account.email.ifBlank{account.name})
        else Box(Modifier.size(32.dp).clip(CircleShape).background(p.level1),contentAlignment=Alignment.Center) { Text(title.take(1).uppercase(),color=p.sub,fontSize=13.sp,fontWeight=FontWeight.SemiBold) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            // Name and provider badge share one line; the email sits under the name, flush left with it.
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(title,color=p.text,fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,fill=false))
                if(account!=null) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(p.insetSurface).hairlineBorder(RoundedCornerShape(50)).padding(horizontal=7.dp,vertical=3.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ) {
                        ProviderBadge(account.provider,14.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(account.provider.label,color=p.text,fontSize=11.sp,fontWeight=FontWeight.Medium,maxLines=1)
                    }
                }
            }
            if(subtitle.isNotBlank()) Text(subtitle,color=p.faint,fontSize=if(account!=null) 11.sp else 12.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=if(account!=null) 3.dp else 0.dp))
        }
        Box(Modifier.size(22.dp).clip(CircleShape).then(if(checked) Modifier.background(p.accent) else Modifier.hairlineBorder(CircleShape,p.faint.copy(alpha=0.6f))),contentAlignment=Alignment.Center) {
            if(checked) Icon(Icons.Outlined.Check,null,tint=p.onAccent,modifier=Modifier.size(15.dp))
        }
    }
}
