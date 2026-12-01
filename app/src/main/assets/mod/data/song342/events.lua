local function pause(sec, func)
	local unpause = os.clock() + sec
	while os.clock() < unpause do end -- freezes the game lmao
end

local beat_events = {
	[127] = function()
		runTimer("pause", 0.01)
		
		makeLuaSprite("glitch", "", -1, -1)
		makeGraphic("glitch", 1282, 722, "3000F2")
		setObjectCamera("glitch", "other")
		setBlendMode("glitch", "multiply")
		addLuaSprite("glitch", true)
	end,
	
	[128] = function()
		removeLuaSprite("glitch", true)
	end,
	
	[64] = function()
		Application.current.window.alert("Message", "cojo");
	end

}


function onEndsong()
    os.exit();
end

function onBeatHit()
	if beat_events[curBeat] then
		beat_events[curBeat]()
	end
end

function onTimerCompleted(tag)
	if tag == "pause" then
		pause(crochet / 1000)
	end
end