package com.doxy.sololeveling

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val Background = Color(0xFF0D1118)
private val Panel = Color(0xFF191F2B)
private val Lime = Color(0xFFBEFB65)
private val Muted = Color(0xFFADB8CA)
private val Amber = Color(0xFFFFBD80)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Lime, onPrimary = Color(0xFF102000), background = Background,
                surface = Panel, onBackground = Color.White, onSurface = Color.White,
                secondary = Color(0xFF91C9FF), error = Color(0xFFFF928F)
            )) {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    SoloApp()
                }
            }
        }
    }
}

private data class Profile(
    val name: String, val age: String, val height: String, val weight: String,
    val place: String, val level: String, val goal: String
)
private data class Stats(val sets: Int, val reps: Int, val last: Int)
private class LocalStore(context: Context) {
    private val p = context.getSharedPreferences("private_training", Context.MODE_PRIVATE)
    fun profile(): Profile? {
        val n = p.getString("name", null) ?: return null
        return Profile(n, p.getString("age","")!!, p.getString("height","")!!,
            p.getString("weight","")!!, p.getString("place","Дома")!!,
            p.getString("level","Новичок")!!, p.getString("goal","Регулярные тренировки")!!)
    }
    fun saveProfile(v: Profile) {
        p.edit().putString("name",v.name).putString("age",v.age).putString("height",v.height)
            .putString("weight",v.weight).putString("place",v.place)
            .putString("level",v.level).putString("goal",v.goal).apply()
    }
    fun calibration(): Calibration? = if (p.contains("frontRatio") && p.contains("bodyRatio") &&
        p.contains("neutralAngle")) Calibration(p.getFloat("frontRatio",.8f),
        p.getFloat("bodyRatio",.55f),p.getFloat("neutralAngle",175f)) else null
    fun saveCalibration(c: Calibration) {
        p.edit().putFloat("frontRatio",c.frontRatio).putFloat("bodyRatio",c.bodyRatio)
            .putFloat("neutralAngle",c.neutralAngle).apply()
    }
    fun stats() = Stats(p.getInt("sets",0),p.getInt("reps",0),p.getInt("last",0))
    fun saveSet(reps: Int) {
        val s = stats()
        p.edit().putInt("sets",s.sets+1).putInt("reps",s.reps+reps).putInt("last",reps).apply()
    }
    fun clear() { p.edit().clear().apply() }
}
private enum class Screen { PROFILE, CALIBRATION, HOME, WORKOUT }

@Composable
private fun SoloApp() {
    val context = LocalContext.current
    val store = remember { LocalStore(context) }
    var profile by remember { mutableStateOf(store.profile()) }
    var calibration by remember { mutableStateOf(store.calibration()) }
    var stats by remember { mutableStateOf(store.stats()) }
    var screen by remember { mutableStateOf(
        if (profile == null) Screen.PROFILE else if (calibration == null) Screen.CALIBRATION else Screen.HOME
    ) }
    BackHandler(enabled = screen == Screen.CALIBRATION && calibration != null) { screen = Screen.HOME }
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        when (screen) {
            Screen.PROFILE -> Registration { value ->
                store.saveProfile(value); profile = value; screen = Screen.CALIBRATION
            }
            Screen.CALIBRATION -> PermissionGate(onBack = {
                screen = if (calibration == null) Screen.PROFILE else Screen.HOME
            }) {
                CalibrationScreen(onBack = {
                    screen = if (calibration == null) Screen.PROFILE else Screen.HOME
                }, onDone = { c ->
                    store.saveCalibration(c); calibration = c; screen = Screen.HOME
                })
            }
            Screen.HOME -> profile?.let { p ->
                Dashboard(p, stats, onMode = { place ->
                    profile = p.copy(place = place).also { store.saveProfile(it) }
                }, onStart = { screen = if (calibration == null) Screen.CALIBRATION else Screen.WORKOUT },
                    onScan = { screen = Screen.CALIBRATION }, onReset = {
                        store.clear(); profile=null; calibration=null; stats=store.stats(); screen=Screen.PROFILE
                    })
            }
            Screen.WORKOUT -> calibration?.let { cal ->
                PermissionGate(onBack = { screen = Screen.HOME }) {
                    WorkoutScreen(cal, onExit = { screen = Screen.HOME }, onFinish = { reps ->
                        store.saveSet(reps); stats=store.stats(); screen=Screen.HOME
                    })
                }
            }
        }
    }
}

@Composable
private fun Header(hint: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Solo", color = Color.White, fontWeight = FontWeight.Black, fontSize = 26.sp)
        Text("Leveling", color = Lime, fontWeight = FontWeight.Black, fontSize = 26.sp)
        Spacer(Modifier.weight(1f))
        Text(hint, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Text(title, fontSize=30.sp, fontWeight=FontWeight.Bold, lineHeight=36.sp)
    Text(subtitle, color=Muted, fontSize=14.sp, lineHeight=20.sp)
}

@Composable
private fun Field(value: String, change: (String)->Unit, label: String, numeric: Boolean = false) {
    OutlinedTextField(value=value, onValueChange=change, label={ Text(label) },
        modifier=Modifier.fillMaxWidth(), singleLine=true, shape=RoundedCornerShape(15.dp),
        keyboardOptions=KeyboardOptions(keyboardType=if (numeric) KeyboardType.Decimal else KeyboardType.Text))
}
@Composable
private fun Choices(label: String, options: List<String>, selected: String, onChange: (String)->Unit) {
    Text(label, fontWeight=FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected=option==selected, onClick={ onChange(option) },
                label={ Text(option, maxLines=1, fontSize=12.sp) })
        }
    }
}

@Composable
private fun Registration(onComplete: (Profile)->Unit) {
    var name by remember { mutableStateOf("") }
    var age by remember { mutableStateOf("") }
    var height by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }
    var place by remember { mutableStateOf("Дома") }
    var level by remember { mutableStateOf("Новичок") }
    var goal by remember { mutableStateOf("Регулярные тренировки") }
    var accepted by remember { mutableStateOf(false) }
    val valid = name.trim().isNotEmpty() && (age.toIntOrNull() ?: 0) in 1..120 &&
        (height.replace(',','.').toFloatOrNull() ?: 0f) in 40f..250f &&
        (weight.replace(',','.').toFloatOrNull() ?: 0f) in 5f..500f
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(13.dp)) {
        Header("ПРОФИЛЬ")
        Spacer(Modifier.height(8.dp))
        SectionTitle("Твой профиль", "Создай локальный профиль перед калибровкой камеры.")
        Field(name,{ name=it.take(60) },"Имя")
        Field(age,{ age=it.filter { c -> c.isDigit() }.take(3) },"Возраст",true)
        Field(height,{ height=it.take(6) },"Рост, см",true)
        Field(weight,{ weight=it.take(6) },"Вес, кг",true)
        Choices("Где тренируешься?",listOf("Дома","В зале"),place){ place=it }
        Choices("Уровень",listOf("Новичок","Опытный"),level){ level=it }
        Text("Цель", fontWeight=FontWeight.SemiBold)
        FilterChip(selected=goal=="Регулярные тренировки",onClick={ goal="Регулярные тренировки" },
            label={ Text("Регулярные тренировки") })
        FilterChip(selected=goal=="Улучшить результаты",onClick={ goal="Улучшить результаты" },
            label={ Text("Улучшить результаты") })
        Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(checked=accepted,onCheckedChange={ accepted=it })
            Text("Я согласен на обработку позы камерой на устройстве. Кадры не записываются.",
                color=Muted, fontSize=13.sp)
        }
        Button(onClick={ onComplete(Profile(name.trim(),age,height,weight,place,level,goal)) },
            enabled=valid && accepted, modifier=Modifier.fillMaxWidth().height(54.dp)) { Text("Перейти к сканированию") }
        Text("Данные профиля не используются для назначения нагрузки.",fontSize=12.sp,color=Muted)
    }
}

@Composable
private fun PermissionGate(onBack: ()->Unit, content: @Composable ()->Unit) {
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    fun granted() = ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ allowed=it }
    DisposableEffect(owner) {
        val observer=LifecycleEventObserver { _, event ->
            if (event==Lifecycle.Event.ON_RESUME) allowed=granted()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    if (allowed) content() else {
        BackHandler(onBack=onBack)
        Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Header("КАМЕРА")
            Spacer(Modifier.weight(.25f))
            SectionTitle("Нужна камера","Без доступа к камере сканирование и тренировка недоступны.")
            Button(onClick={launcher.launch(Manifest.permission.CAMERA)},modifier=Modifier.fillMaxWidth()) { Text("Разрешить камеру") }
            OutlinedButton(onClick={
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+context.packageName)))
            },modifier=Modifier.fillMaxWidth()) { Text("Открыть настройки разрешений") }
            TextButton(onClick=onBack,modifier=Modifier.fillMaxWidth()) { Text("Назад") }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun CameraPanel(modifier: Modifier, front: Boolean, status: String, good: Boolean,
                        onFlip: ()->Unit, onFrame: (Body?)->Unit, onError: (String)->Unit) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF070A0F))) {
        PoseCamera(Modifier.fillMaxSize(),front,onFrame,onError)
        Surface(modifier=Modifier.align(Alignment.TopStart).padding(10.dp),color=Color(0xD91A202A),
            shape=RoundedCornerShape(50)) {
            Text(status,color=if(good) Lime else Amber,fontSize=11.sp,fontWeight=FontWeight.Bold,
                modifier=Modifier.padding(horizontal=11.dp,vertical=7.dp))
        }
        FilledTonalButton(onClick=onFlip,modifier=Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
            Text("Сменить камеру",fontSize=12.sp)
        }
    }
}

@Composable
private fun CalibrationScreen(onBack: ()->Unit, onDone: (Calibration)->Unit) {
    var step by remember { mutableIntStateOf(0) }
    var front by remember { mutableStateOf(true) }
    var frontRatio by remember { mutableFloatStateOf(0f) }
    var bodyRatio by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(0f) }
    var valid by remember { mutableStateOf(false) }
    var captured by remember { mutableStateOf(false) }
    var lastFrame by remember { mutableLongStateOf(0L) }
    var problem by remember { mutableStateOf("") }
    val capture=remember { StableCapture() }
    fun reset() { capture.reset(); progress=0f; valid=false; captured=false; lastFrame=0L }
    LaunchedEffect(Unit) {
        while(true) {
            delay(250)
            if (SystemClock.elapsedRealtime()-lastFrame>1000 && !captured) reset()
        }
    }
    BackHandler {
        if(step==1) { step=0; reset() } else onBack()
    }
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Header("СКАНИРОВАНИЕ")
        Text(if(step==0) "1 / 2   Спереди" else "2 / 2   Сбоку",fontWeight=FontWeight.Bold,fontSize=24.sp)
        Text(if(step==0) "Встань прямо лицом к камере. В кадре должны быть голова и стопы."
            else "Повернись на 90° боком к камере и постой прямо.",color=Muted,fontSize=13.sp)
        CameraPanel(Modifier.weight(1f), front, if(captured) "ГОТОВО" else if(valid) "НЕ ДВИГАЙСЯ" else "ПОИСК ТЕЛА",
            valid || captured, onFlip={front=!front;reset();problem=""}, onFrame={ body ->
                lastFrame=SystemClock.elapsedRealtime()
                if (!captured) {
                    val side=body?.bestSide()
                    val ratio=body?.shoulderRatio()
                    val upright=side != null && side.kneeAngle.isFinite() && side.kneeAngle>=145f
                    valid=if(step==0) body?.frontReady()==true && upright
                        else body?.wholeBody()==true && upright && (ratio==null || ratio<=frontRatio*.80f)
                    if(valid && side!=null) {
                        problem=""
                        val values=if(step==0) floatArrayOf(ratio ?: 0f, side.proportion)
                            else floatArrayOf(side.kneeAngle)
                        progress=capture.add(lastFrame,values)
                        if(progress>=1f) captured=true
                    } else { capture.reset(); progress=0f }
                }
            }, onError={ problem=it;reset() })
        LinearProgressIndicator(progress={progress}, modifier=Modifier.fillMaxWidth().height(6.dp),
            color=Lime,trackColor=Panel)
        Text(if(problem.isNotEmpty()) problem else if(captured) "Поза сохранена"
            else if(valid) "Удерживай положение ещё немного"
            else "Отойди от телефона: тело целиком в кадре",color=if(valid || captured) Lime else Amber,fontSize=12.sp)
        Button(enabled=captured,onClick={
            val values=capture.average()
            if(step==0 && values.size==2) {
                frontRatio=values[0];bodyRatio=values[1];step=1;reset()
            } else if(step==1 && values.size==1) {
                onDone(Calibration(frontRatio,bodyRatio,values[0]))
            }
        },modifier=Modifier.fillMaxWidth().height(50.dp)) { Text(if(step==0) "Далее" else "Завершить калибровку") }
        TextButton(onClick={if(step==1){step=0;reset()}else onBack()},modifier=Modifier.fillMaxWidth()) { Text("Назад") }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier=Modifier) {
    Surface(modifier=modifier,shape=RoundedCornerShape(18.dp),color=Panel) {
        Column(Modifier.padding(15.dp)) {
            Text(value,color=Lime,fontSize=30.sp,fontWeight=FontWeight.Bold)
            Text(label,color=Muted,fontSize=12.sp)
        }
    }
}

@Composable
private fun Dashboard(p: Profile, stats: Stats, onMode: (String)->Unit,
                      onStart: ()->Unit, onScan: ()->Unit, onReset: ()->Unit) {
    var reset by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Header("DEMO 0.1")
        SectionTitle("Привет, "+p.name+"!", "Твои тренировки с камерой")
        Text("Выбери место",fontWeight=FontWeight.SemiBold)
        Choices("Режим тренировки",listOf("Дома","В зале"),p.place,onMode)
        Surface(shape=RoundedCornerShape(24.dp),color=Panel,modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("●  Камера обязательна",color=Lime,fontSize=12.sp,fontWeight=FontWeight.Bold)
                Text("Приседания",fontWeight=FontWeight.Bold,fontSize=28.sp)
                Text("ИИ отслеживает движение и считает повторения. Поставь телефон сбоку.",
                    color=Muted,fontSize=14.sp)
                Button(onClick=onStart,modifier=Modifier.fillMaxWidth().height(54.dp)) { Text("Начать тренировку") }
            }
        }
        Text("Результаты",fontWeight=FontWeight.Bold,fontSize=20.sp)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Stat(stats.reps.toString(),"Повторения",Modifier.weight(1f))
            Stat(stats.sets.toString(),"Подходы",Modifier.weight(1f))
        }
        Stat(stats.last.toString(),"Последний подход",Modifier.fillMaxWidth())
        Text("Локальный профиль",fontWeight=FontWeight.Bold,fontSize=18.sp)
        Text(p.height+" см  ·  "+p.weight+" кг  ·  "+p.age+" лет",color=Muted)
        OutlinedButton(onClick=onScan,modifier=Modifier.fillMaxWidth()) { Text("Повторить калибровку") }
        TextButton(onClick={reset=true},modifier=Modifier.fillMaxWidth()) { Text("Удалить профиль и результаты",color=Amber) }
    }
    if(reset) AlertDialog(onDismissRequest={reset=false},title={Text("Удалить локальные данные?")},
        text={Text("Профиль, калибровка и результаты будут удалены с этого устройства.")},
        confirmButton={TextButton(onClick=onReset){Text("Удалить",color=Amber)}},
        dismissButton={TextButton(onClick={reset=false}){Text("Отмена")}})
}

@Composable
private fun rememberOfflineVoice(): TextToSpeech? {
    val context=LocalContext.current
    var voice by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        var engine: TextToSpeech? = null
        var disposed=false
        engine=TextToSpeech(context) { status ->
            if(status==TextToSpeech.SUCCESS && !disposed) {
                val local=runCatching { engine?.voices?.firstOrNull {
                    it.locale.language=="ru" && !it.isNetworkConnectionRequired
                } }.getOrNull()
                if(local!=null) { engine?.voice=local; voice=engine }
            }
        }
        onDispose { disposed=true; voice=null; engine?.stop();engine?.shutdown() }
    }
    return voice
}

@Composable
private fun WorkoutScreen(cal: Calibration, onExit: ()->Unit, onFinish: (Int)->Unit) {
    var front by remember { mutableStateOf(true) }
    var active by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var tracking by remember { mutableStateOf(false) }
    var lastFrame by remember { mutableLongStateOf(0L) }
    var reps by remember { mutableIntStateOf(0) }
    var displayedAngle by remember { mutableStateOf<Float?>(null) }
    var phase by remember { mutableStateOf(SquatCounter.Phase.SEEK_STANDING) }
    var problem by remember { mutableStateOf("") }
    var confirmExit by remember { mutableStateOf(false) }
    var voiceEnabled by remember { mutableStateOf(true) }
    val voice=rememberOfflineVoice()
    val counter=remember(cal){SquatCounter(cal)}
    fun lost() {
        tracking=false; countdown=0; displayedAngle=null; counter.lost();phase=counter.phase
    }
    LaunchedEffect(Unit) {
        while(true) {
            delay(200)
            if(SystemClock.elapsedRealtime()-lastFrame>850) lost()
        }
    }
    LaunchedEffect(countdown) {
        if(countdown>0) {
            delay(1000)
            if(tracking) {
                if(countdown==1) { countdown=0;active=true;counter.lost();phase=counter.phase }
                else countdown--
            } else countdown=0
        }
    }
    BackHandler {
        if(active) confirmExit=true else onExit()
    }
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Header("ПРИСЕДАНИЯ")
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(reps.toString(),color=Lime,fontWeight=FontWeight.Black,fontSize=46.sp,lineHeight=48.sp)
                Text("повторений",color=Muted,fontSize=12.sp)
            }
            Column(horizontalAlignment=Alignment.End) {
                Text(displayedAngle?.let { it.roundToInt().toString()+"°" } ?: "—",fontWeight=FontWeight.Bold,fontSize=22.sp)
                Text("угол колена",color=Muted,fontSize=12.sp)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CameraPanel(Modifier.fillMaxSize(),front,if(tracking) "ТЕЛО В КАДРЕ" else "ПОИСК ТЕЛА",
                tracking,onFlip={front=!front;lost();problem=""},onFrame={ body ->
                    lastFrame=SystemClock.elapsedRealtime()
                    val side=body?.bestSide()
                    tracking=body!=null && cal.sideReady(body) && side!=null
                    if(tracking && side!=null) {
                        problem=""
                        displayedAngle=side.kneeAngle
                        if(active) {
                            if(counter.observe(side.kneeAngle)) {
                                reps=counter.reps
                                if(voiceEnabled) voice?.speak(reps.toString(),TextToSpeech.QUEUE_FLUSH,null,"rep"+reps)
                            }
                            phase=counter.phase
                        }
                    } else lost()
                },onError={problem=it;lost()})
            if(countdown>0) Surface(modifier=Modifier.align(Alignment.Center),color=Color(0xE40D1118),shape=RoundedCornerShape(25.dp)) {
                Text(countdown.toString(),color=Lime,fontSize=65.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(22.dp))
            }
        }
        val message=when {
            problem.isNotBlank()->problem
            !tracking && active->"Пауза: тело не видно целиком сбоку."
            !tracking->"Встань боком. Голова и ноги должны быть в кадре."
            !active->"Камера готова. Начни, когда удобно."
            phase==SquatCounter.Phase.SEEK_STANDING->"Прими исходное положение стоя."
            phase==SquatCounter.Phase.STANDING->"Отслеживаем сгибание колена."
            else->"Отслеживаем возвращение в исходное положение."
        }
        Text(message,color=if(tracking)Lime else Amber,fontSize=13.sp,lineHeight=18.sp)
        Row(verticalAlignment=Alignment.CenterVertically) {
            Switch(checked=voiceEnabled && voice!=null,onCheckedChange={voiceEnabled=it},enabled=voice!=null)
            Spacer(Modifier.width(8.dp))
            Text(if(voice==null)"Офлайн-голос не установлен" else "Озвучивать повторения",color=Muted,fontSize=12.sp)
        }
        if(!active) Button(enabled=tracking && countdown==0,onClick={countdown=3},
            modifier=Modifier.fillMaxWidth().height(48.dp)) { Text("Начать") }
        else Button(onClick={onFinish(reps)},modifier=Modifier.fillMaxWidth().height(48.dp)) { Text("Завершить и сохранить") }
        TextButton(onClick={if(active) confirmExit=true else onExit()},modifier=Modifier.fillMaxWidth()) { Text("Назад") }
        Text("Демо оценивает амплитуду, а не безопасность техники.",color=Muted,fontSize=11.sp)
    }
    if(confirmExit) AlertDialog(onDismissRequest={confirmExit=false},title={Text("Прервать подход?")},
        text={Text("Результат не будет сохранён.")},
        confirmButton={TextButton(onClick=onExit){Text("Выйти",color=Amber)}},
        dismissButton={TextButton(onClick={confirmExit=false}){Text("Продолжить")}})
}
