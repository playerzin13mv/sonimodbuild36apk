function onCreate()
   for i=0, getProperty('unspawnNotes.length') do
      if not getPropertyFromGroup('unspawnNotes', i, 'mustPress') then
         local OpponentScrollSpeedMultiplier = 2
         setPropertyFromGroup('unspawnNotes', i, 'multSpeed', OpponentScrollSpeedMultiplier)
      end
   end
end

-- Change The X to any number you want.