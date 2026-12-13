package com.echo.tutor.topic

import com.echo.tutor.llm.Topic

/**
 * 内置话题库：8 个分类 × 15 条 = 120 条。
 *
 * 三条写作规则（决定了这些话题好不好用）：
 * 1. **必须有钩子**——不是"你喜不喜欢旅行"，而是"你旅行时会不会找熟悉的餐厅"，
 *    给一个具体到能立刻反驳的东西。
 * 2. **带一点老师自己的态度**——"我总觉得…"，学生才有话可接，不容易一句答完冷场。
 * 3. **能延展**——答案不是一个词，也不是需要专业知识。雅思 Part 1/2 的难度带。
 *
 * 全部离线、零成本，所以列宽一点不心疼。
 */
object TopicBank {

    val categories = listOf("日常", "职场", "科技", "旅行", "学习", "情感", "健康", "文化")

    private fun t(id: String, cat: String, en: String, zh: String, title: String) =
        Topic(id, cat, en, zh, title)

    val all: List<Topic> = listOf(

        // ---------------- 日常 15 ----------------
        t("commute", "日常", "How long is your commute? I'm curious whether people in your city have gotten used to long rides.", "你通勤要多久？我挺好奇你所在城市的人是不是已经习惯长距离通勤了。", "你的通勤有多长"),
        t("food_delivery", "日常", "Delivery apps have basically replaced cooking for a lot of people. Do you still cook?", "外卖 App 基本上替很多人解决了做饭。你现在还自己下厨吗？", "你还自己做饭吗"),
        t("weekend", "日常", "What does a normal Saturday look like for you? Not the ideal one, the actual one.", "你普通的周六是什么样？不是理想版，是真实版。", "真实的周六什么样"),
        t("sleep", "日常", "Do you get enough sleep? I keep reading that people are sleeping less than ten years ago.", "你睡够了吗？我一直看到说现在人比十年前睡得少。", "你睡够了吗"),
        t("phone", "日常", "How many hours a day do you spend on your phone? Be honest.", "你每天花多少小时在手机上？老实说。", "每天刷几小时手机"),
        t("city", "日常", "What's one thing about your city that visitors always get wrong?", "关于你所在的城市，有一件事外地人总是搞错，是什么？", "外地人总搞错的本地事"),
        t("neighbors", "日常", "Do you know your neighbors? I feel like nobody does anymore.", "你认识你的邻居吗？我感觉现在没人认识了。", "你认识邻居吗"),
        t("exercise", "日常", "Do you exercise at all? I keep starting and then stopping after two weeks.", "你运动吗？我总是开始两周就停。", "运动能坚持多久"),
        t("morning", "日常", "Are you a morning person or does your day really start at noon?", "你是早起型，还是你的一天其实从中午才开始？", "你是早起的人吗"),
        t("cooking", "日常", "What's the one dish you can actually make well? Not the one you claim you can.", "你真正做得好的菜是哪一道？不是你说你会做的那道。", "你真正会做的菜"),
        t("laundry", "日常", "Do you do chores on a schedule, or when there's nothing clean left to wear?", "你做家务是按计划来，还是等到没干净衣服穿了才做？", "家务是怎么安排的"),
        t("queue", "日常", "How do you feel about waiting in line? I've seen people lose their minds over ten minutes.", "你怎么看待排队？我见过有人为十分钟就崩溃。", "你受得了排队吗"),
        t("pet", "日常", "Would you get a pet if your place allowed it? What's stopping you?", "如果住处允许，你会养宠物吗？什么在拦着你？", "你会养宠物吗"),
        t("noise", "日常", "What noise in your neighborhood drives you crazy? For me it's renovation drills.", "你家附近什么噪音最让你抓狂？我的是装修电钻。", "什么噪音最烦人"),
        t("rain", "日常", "What do you actually do on a rainy weekend? I usually just give up and stay in.", "下雨的周末你真正会做什么？我通常是直接放弃、待在家。", "下雨天你干什么"),

        // ---------------- 职场 15 ----------------
        t("job_change", "职场", "A lot of people switched jobs in the past two years. Have you ever thought about leaving yours?", "这两年很多人跳槽。你有没有想过离开现在的工作？", "有没有想过跳槽"),
        t("money", "职场", "Do you think salary is the most important thing in a job, or would you trade money for time?", "你觉得薪资是工作里最重要的吗，还是你愿意用钱换时间？", "钱和时间的取舍"),
        t("boss", "职场", "What's the best boss you've had? What made them different?", "你遇到过最好的上司是谁？他哪里不一样？", "最好的上司什么样"),
        t("meeting", "职场", "How many meetings do you have a week? How many actually need you there?", "你一周开几个会？有几个真的需要你在？", "一周开几个没用的会"),
        t("overtime", "职场", "Do you work overtime often? Is it expected where you work, or your own choice?", "你经常加班吗？是公司默认的，还是你自己选的？", "加班是自愿的吗"),
        t("interview", "职场", "What's the hardest interview question you've been asked? How did you answer?", "你被问过最难的面试题是什么？你怎么答的？", "最难的面试题"),
        t("remote_team", "职场", "If your team went fully remote, would things get better or worse?", "如果你们团队完全远程，会变好还是变糟？", "全员远程会怎样"),
        t("career_change", "职场", "If money weren't an issue, what would you do for work?", "如果钱不是问题，你会做什么工作？", "不缺钱你想做什么"),
        t("first_job", "职场", "Tell me about your first job. What did you get completely wrong at the beginning?", "说说你的第一份工作。刚开始你哪件事完全做错了？", "第一份工作干砸了什么"),
        t("small_talk", "职场", "Do you find small talk with colleagues exhausting or useful?", "你觉得和同事闲聊是累人还是有用？", "和同事闲聊累吗"),
        t("deadline", "职场", "How do you handle a deadline you know you're going to miss?", "明知赶不上的截止日期，你会怎么处理？", "赶不上交付怎么办"),
        t("presentation", "职场", "How do you feel about presenting in front of a room? I still get nervous.", "在一屋子人面前做演示你什么感觉？我现在还会紧张。", "当众演讲你紧张吗"),
        t("feedback", "职场", "When was the last time someone gave you feedback that actually changed how you work?", "上一次有人给你让你真正改变工作方式的反馈是什么时候？", "什么反馈改变了你"),
        t("workation", "职场", "Would you work from another city for a month if you could? What would break?", "如果可以，你会去另一个城市工作一个月吗？什么会出问题？", "异地办公一个月"),
        t("resign", "职场", "What would have to happen for you to resign tomorrow?", "要发生什么事，你明天就会辞职？", "什么事会让你立刻辞职"),

        // ---------------- 科技 15 ----------------
        t("ai_bubble", "科技", "Everyone keeps talking about AI these days. Do you think it's changing how you work, or is it still mostly hype?", "现在人人都在聊 AI。你觉得它真的在改变你的工作，还是大部分是炒作？", "AI 到底改变了什么"),
        t("ai_writing", "科技", "Have you ever used AI to write something for work? Would you tell your boss?", "你有没有用 AI 写过工作上的东西？你会告诉老板吗？", "用 AI 写东西要不要说"),
        t("smart_home", "科技", "Do you have any smart home stuff? Is it actually useful or just a toy?", "你有智能家居吗？是真有用还是玩具？", "智能家居真有用吗"),
        t("streaming", "科技", "How many streaming subscriptions do you pay for? Do you know the total?", "你订了几个视频会员？你知道总共多少钱吗？", "你订了几个会员"),
        t("ev", "科技", "Would you buy an electric car next? What's actually stopping you?", "下一辆车你会买电车吗？真正让你犹豫的是什么？", "你为什么不买电车"),
        t("privacy", "科技", "Do you actually read privacy settings, or just click agree like the rest of us?", "你会认真看隐私设置吗，还是跟我们一样点同意？", "隐私设置你真看吗"),
        t("short_video", "科技", "Short video apps eat hours without you noticing. Has that happened to you?", "短视频 App 不知不觉就吃掉几个小时。你有过吗？", "短视频吃了你多少时间"),
        t("remote_work", "科技", "Do you work better at home or in an office? What surprised you about it?", "你在家效率高还是在办公室高？有什么出乎意料的？", "在家和在办公室哪个强"),
        t("ai_jobs", "科技", "Which jobs do you think AI will actually replace first? Yours included.", "你觉得 AI 真正会先替代哪些工作？包括你自己的。", "AI 会先替代谁"),
        t("password", "科技", "Do you use the same password everywhere? You can lie to me.", "你是不是哪儿都用同一个密码？你可以骗我。", "你密码都一样吗"),
        t("gadget", "科技", "What's the last gadget you bought that you actually still use?", "你上一次买的电子产品，现在还在用的那个是什么？", "哪个电子产品你真在用"),
        t("search", "科技", "Do you still Google things, or do you ask an AI now? Has the quality changed?", "你现在还谷歌吗，还是直接问 AI？质量变了吗？", "你还用搜索引擎吗"),
        t("screen_time", "科技", "What's your screen time this week? Are you going to do anything about it?", "你这周屏幕使用时间多少？打算做点什么吗？", "这周屏幕时间多少"),
        t("game", "科技", "Do you play games? What's the one that actually pulled you in recently?", "你玩游戏吗？最近真正把你吸进去的是哪个？", "最近沉迷什么游戏"),
        t("backup", "科技", "Have you ever lost a phone or a hard drive with everything on it?", "你有没有丢过手机或硬盘，里面装着全部东西？", "你丢过数据吗"),

        // ---------------- 旅行 15 ----------------
        t("travel_plan", "旅行", "If you could take a week off next month, where would you go and why?", "如果下个月能休一周，你会去哪，为什么？", "休假一周去哪"),
        t("travel_style", "旅行", "Do you plan trips in detail, or just show up and figure it out?", "你旅行会详细计划，还是到了再说？", "计划派还是随性派"),
        t("packing", "旅行", "What's the one thing you always overpack? I always bring too many shoes.", "你每次必带太多的一样东西是什么？我总带太多鞋。", "你总是多带什么"),
        t("bad_trip", "旅行", "What's the worst trip you've ever taken? Does it make a good story now?", "你经历过最糟的一次旅行是什么？现在听起来像个好故事了吗？", "最糟的一次旅行"),
        t("local_food", "旅行", "When you travel, do you look for local food or find somewhere familiar?", "你旅行时找当地菜还是找熟悉的？", "旅行时吃什么"),
        t("solo_travel", "旅行", "Have you ever traveled alone? Would you do it again?", "你一个人旅行过吗？还会再来一次吗？", "你敢一个人旅行吗"),
        t("stay", "旅行", "Hotel or Airbnb? What actually decides it for you?", "酒店还是民宿？真正决定你选哪个的是什么？", "酒店还是民宿"),
        t("photo", "旅行", "Do you take photos when you travel, or just experience it? I'm always torn.", "旅行时你会拍照还是就单纯体验？我总在纠结。", "旅行要不要拍照"),
        t("long_flight", "旅行", "How do you survive a twelve-hour flight? I can never sleep on planes.", "十二小时的飞机你怎么熬？我在飞机上从来睡不着。", "长途飞机怎么熬"),
        t("tourist_trap", "旅行", "What's the most overrated place you've been to? Be honest.", "你去过最名不副实的地方是哪个？老实说。", "最被高估的景点"),
        t("language_barrier", "旅行", "Have you ever been somewhere you couldn't speak the language at all? How did you manage?", "你有没有去过完全不会当地语言的地方？你怎么应付的？", "语言不通怎么办"),
        t("budget_travel", "旅行", "Can you actually enjoy a trip on a tight budget, or does it ruin it?", "预算很紧的旅行你真的能享受吗，还是全毁了？", "穷游你能享受吗"),
        t("return_place", "旅行", "Is there a place you'd go back to every year if you could?", "有没有一个地方，如果可以你愿意每年都回去？", "想每年都去的地方"),
        t("travel_alone_vs_group", "旅行", "Do you prefer traveling with friends or alone? What's the actual difference?", "你更喜欢和朋友一起还是独自旅行？真正的差别在哪？", "结伴还是独行"),
        t("jet_lag", "旅行", "How long does it take you to recover from jet lag? I'm useless for a week.", "你倒时差要多久？我要废一周。", "倒时差要多久"),

        // ---------------- 学习 15 ----------------
        t("english", "学习", "Why do you want to improve your English? Was there a specific moment that made you decide?", "你为什么要提升英语？有没有某个具体时刻让你下决心？", "为什么想练英语"),
        t("speaking_fear", "学习", "What's the scariest part of speaking English for you — grammar, accent, or being judged?", "说英语最让你害怕的是哪部分：语法、口音，还是怕被评价？", "开口最怕什么"),
        t("memory", "学习", "Do you forget words right after learning them? How do you deal with that?", "你学完单词马上就忘吗？你怎么处理的？", "单词怎么才能记住"),
        t("habit", "学习", "What's a habit you've actually managed to keep? How did it stick?", "你真正坚持下来的一个习惯是什么？怎么坚持住的？", "你坚持住了什么习惯"),
        t("reading", "学习", "Do you read in English? What was the first thing you finished?", "你会读英文吗？你读完的第一本/篇是什么？", "你读得完英文书吗"),
        t("movie_subtitle", "学习", "Do you watch shows with subtitles? Has it actually helped?", "你看剧带字幕吗？真有用吗？", "看剧带字幕有用吗"),
        t("mistake", "学习", "Tell me about a mistake you made recently. What did you learn from it?", "说一个你最近犯的错。你从中学到了什么？", "最近犯过什么错"),
        t("goal", "学习", "What's one thing you want to be able to do in English a year from now?", "一年后你希望自己能用英语做成一件事，是什么？", "一年后想用英语做什么"),
        t("translate_in_head", "学习", "Do you translate in your head before you speak? How do you stop doing that?", "你说之前会先在脑子里翻译吗？怎么才能不这样？", "脑子里先翻译"),
        t("pronunciation", "学习", "Which sound in English is hardest for you? For a lot of people it's 'th'.", "英语里哪个音对你最难？很多人是 th。", "哪个音最难发"),
        t("study_time", "学习", "When do you actually study? Morning, commute, or right before bed?", "你真正学习的时段是什么时候？早上、通勤、还是睡前？", "你什么时候学习"),
        t("teacher", "学习", "Have you ever had a teacher who made you like a subject you hated?", "你有没有遇到过一个老师，让你喜欢上原本讨厌的科目？", "哪个老师改变了你"),
        t("exam", "学习", "Do exams measure anything real? Or do you forget everything a week later?", "考试真的能衡量什么吗？还是你一周后就全忘了？", "考试有意义吗"),
        t("skill", "学习", "What's a skill you'd learn if it took exactly one month?", "如果一个技能正好要学一个月，你会学什么？", "一个月能学什么"),
        t("stuck", "学习", "When you get stuck learning something, what do you usually do first?", "学东西卡住的时候，你第一件事通常做什么？", "卡住了你怎么办"),

        // ---------------- 情感 15 ----------------
        t("old_friend", "情感", "Do you still talk to your best friend from school? What happened?", "你还和上学时最好的朋友联系吗？后来怎么了？", "老朋友还联系吗"),
        t("sorry", "情感", "What's the hardest apology you've ever had to make?", "你做过最难的道歉是什么？", "最难的一次道歉"),
        t("family_call", "情感", "How often do you call your parents? Does it feel like an obligation?", "你多久给父母打一次电话？会觉得是任务吗？", "多久给父母打电话"),
        t("first_impression", "情感", "What do people usually get wrong about you when they first meet you?", "别人第一次见你时通常误会你什么？", "别人误会你什么"),
        t("lonely", "情感", "Have you ever felt lonely in a city full of people? What helped?", "你有没有在满是人的城市里感到孤独？什么帮到了你？", "城市里的孤独"),
        t("argument", "情感", "How do you argue? Do you go quiet or say everything at once?", "你吵架是什么样？是沉默还是全部一次说出来？", "你吵架什么样"),
        t("gift", "情感", "What's the best gift you've ever received? Was it expensive?", "你收过最好的礼物是什么？贵吗？", "最好的礼物"),
        t("trust", "情感", "What makes you trust someone quickly? Or does it take years?", "什么让你很快信任一个人？还是需要好几年？", "你怎么信任一个人"),
        t("goodbye", "情感", "Have you ever had to say goodbye to someone you didn't want to lose?", "你有没有不得不和一个不想失去的人告别？", "最难的一次告别"),
        t("roommate", "情感", "What's the worst roommate story you have? I know everyone has one.", "你遇过最糟的室友是什么样？我知道每个人都有。", "最糟的室友"),
        t("crush", "情感", "Do you believe in the idea of 'the one', or is that just a movie thing?", "你相信「命中注定的那个人」吗，还是那只是电影里的东西？", "你信命中注定吗"),
        t("praise", "情感", "Do you take compliments well, or do you immediately deflect?", "别人夸你你能坦然接受吗，还是马上否认？", "被夸你会怎样"),
        t("jealous", "情感", "Do you ever get jealous of friends who seem to have it figured out?", "你会嫉妒那些看起来什么都想明白了的朋友吗？", "你会嫉妒朋友吗"),
        t("alone_time", "情感", "How much time alone do you need per week before you get irritable?", "你一周需要多少独处时间，不然就会烦躁？", "你需要多少独处"),
        t("regret", "情感", "Is there a decision you'd make differently if you could go back?", "如果能回去，有哪个决定你会做得不一样？", "你想重做的决定"),

        // ---------------- 健康 15 ----------------
        t("health_sleep", "健康", "What time do you actually go to bed? Not what time you should.", "你真正几点睡？不是你该几点睡。", "你真正几点睡"),
        t("breakfast", "健康", "Do you eat breakfast? I skip it and then eat too much at noon.", "你吃早饭吗？我不吃，然后中午吃太多。", "你吃早饭吗"),
        t("steps", "健康", "How many steps do you get a day? Do you actually check?", "你每天走多少步？你真会看吗？", "你每天走多少步"),
        t("back_pain", "健康", "Does your back hurt from sitting? What have you tried?", "你久坐会腰痛吗？试过什么办法？", "久坐腰疼怎么办"),
        t("coffee", "健康", "How many coffees before it becomes a problem? I'm at three.", "你几杯咖啡之后就算过量了？我三杯。", "你几杯咖啡"),
        t("diet", "健康", "Have you ever tried a diet that actually worked? What was different?", "你试过真正有效的饮食法吗？哪里不一样？", "什么减肥法有用"),
        t("stress", "健康", "What do you do when stress gets bad? Do you have a real method?", "压力大的时候你做什么？有真正管用的方法吗？", "压力大你怎么缓解"),
        t("checkup", "健康", "When was your last full checkup? Do you avoid them like most people?", "你上次全面体检是什么时候？你会像大多数人一样躲吗？", "你多久体检一次"),
        t("eyes", "健康", "How many hours a day are your eyes on a screen? Do they hurt?", "你每天盯屏幕几小时？眼睛疼吗？", "眼睛受得了吗"),
        t("walk", "健康", "Do you ever go for a walk with no destination? I can't do it.", "你会没有目的地散步吗？我做不到。", "你会无目的散步吗"),
        t("drink", "健康", "How much water do you actually drink? Not how much you should.", "你真正喝多少水？不是你该喝多少。", "你喝够水了吗"),
        t("gym", "健康", "Do you pay for a gym you don't go to? How long has it been?", "你有没有在为一个不去的健身房付费？多久没去了？", "健身卡你去了吗"),
        t("mental", "健康", "Do you talk to anyone when things get heavy, or do you handle it alone?", "事情压得慌时你会跟人说吗，还是自己扛？", "难受时你会说吗"),
        t("screen_before_bed", "健康", "Do you look at your phone right before sleeping? Does it affect you?", "你睡前会看手机吗？对你有影响吗？", "睡前看手机吗"),
        t("allergy", "健康", "Do you have any allergies? How careful do you have to be when eating out?", "你有过敏吗？在外面吃饭要多小心？", "你有过敏吗"),

        // ---------------- 文化 15 ----------------
        t("movie", "文化", "What's the last movie or show that actually surprised you? Most things feel predictable to me lately.", "你最近看的哪部电影或剧真的让你意外？我最近觉得大部分都挺套路。", "最近哪部片让你意外"),
        t("childhood", "文化", "What did you want to be when you were a kid? Did it change a lot?", "你小时候想做什么？后来变化大吗？", "小时候想做什么"),
        t("music", "文化", "What music do you listen to when nobody's watching? Be specific.", "没人看着的时候你听什么音乐？说具体点。", "你私底下听什么"),
        t("book", "文化", "What's a book that changed how you see something? Not the most famous one you've read.", "哪本书改变了你看待某件事的方式？不是你读过最有名的那本。", "哪本书改变了你"),
        t("tradition", "文化", "Is there a tradition in your family that outsiders would find strange?", "你家有没有外人会觉得奇怪的习俗？", "你家的奇怪习俗"),
        t("festival", "文化", "Do you actually enjoy big holidays, or do you just endure them?", "你真的喜欢大节日吗，还是只是在忍受？", "你真的喜欢过节吗"),
        t("language", "文化", "Is there a word in Chinese that has no English equivalent? Try to explain it.", "中文里有没有一个词在英语里没有对应？试着解释一下。", "无法翻译的中文词"),
        t("superstition", "文化", "Are you superstitious at all? Even a little?", "你有一点迷信吗？哪怕一点点。", "你迷信吗"),
        t("food_culture", "文化", "What's a food from home that foreigners usually misunderstand?", "家乡有什么食物外国人通常理解错？", "被误解的家乡菜"),
        t("generation", "文化", "What's something your parents' generation believes that you don't?", "你父母那一代相信、但你不信的一件事是什么？", "你和父母的分歧"),
        t("city_vs_country", "文化", "Could you live in the countryside for a year? What would you miss first?", "你能在乡下住一年吗？你最先会想念什么？", "你能住乡下吗"),
        t("fashion", "文化", "Do you care about clothes at all? Or do you just grab what's clean?", "你在意穿着吗？还是抓到干净的就穿？", "你在意穿着吗"),
        t("sport", "文化", "Do you follow any sport? What got you into it?", "你会关注什么运动吗？怎么入坑的？", "你关注什么运动"),
        t("art", "文化", "Is there a piece of art, or a place, that made you stop and stare?", "有没有一件艺术品或一个地方，让你停下来愣住？", "什么让你愣住过"),
        t("hero", "文化", "Who's someone you admire that most people have never heard of?", "有没有一个你敬佩、但大多数人没听过的人？", "你敬佩的无名者"),
    )

    fun byCategory(cat: String): List<Topic> =
        if (cat.isBlank() || cat == "全部") all else all.filter { it.category == cat }

    /** 一次给一批，且尽量不和当前话题重复（"换一批"不该换出同一条） */
    fun pick(cat: String, count: Int, exclude: String? = null): List<Topic> {
        val pool = byCategory(cat).filter { it.id != exclude }
        return if (pool.isEmpty()) byCategory(cat).shuffled().take(count) else pool.shuffled().take(count)
    }

    fun random(cat: String, exclude: String? = null): Topic? =
        byCategory(cat).filter { it.id != exclude }.randomOrNull()
            ?: all.filter { it.id != exclude }.randomOrNull()
}
