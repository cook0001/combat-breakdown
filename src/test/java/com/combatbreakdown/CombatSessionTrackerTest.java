package com.combatbreakdown;

import com.combatbreakdown.logic.CombatSessionTracker;
import com.combatbreakdown.logic.CombatSessionTracker.SessionSnapshot;
import com.combatbreakdown.logic.HistorySerializer;
import com.combatbreakdown.logic.HitsplatClassifier;
import com.combatbreakdown.model.FightRecord;
import com.combatbreakdown.model.HitCategory;
import com.combatbreakdown.model.HitDistribution;
import com.combatbreakdown.model.PinnedComparison;
import com.combatbreakdown.model.TargetSummary;
import com.combatbreakdown.model.WeaponStats;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import net.runelite.api.HitsplatID;
import net.runelite.api.Skill;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.util.ImageUtil;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class CombatSessionTrackerTest
{
	@Test
	public void classifiesOutgoingAndIncomingHitsplatsAccurately()
	{
		assertEquals(HitCategory.DIRECT_MISS, HitsplatClassifier.classifyOutgoing(HitsplatID.BLOCK_ME, 0, true));
		assertEquals(HitCategory.DIRECT_HIT, HitsplatClassifier.classifyOutgoing(HitsplatID.DAMAGE_ME, 24, true));
		assertEquals(HitCategory.DIRECT_MAX_HIT, HitsplatClassifier.classifyOutgoing(HitsplatID.DAMAGE_MAX_ME, 45, true));
		assertEquals(HitCategory.STATUS_VENOM, HitsplatClassifier.classifyOutgoing(HitsplatID.VENOM, 12, false));
		assertEquals(HitCategory.STATUS_BURN, HitsplatClassifier.classifyOutgoing(HitsplatID.BURN, 5, false));
		assertEquals(HitCategory.OTHER, HitsplatClassifier.classifyOutgoing(HitsplatID.DAMAGE_OTHER, 30, false));
		assertEquals(HitCategory.OTHER, HitsplatClassifier.classifyOutgoing(HitsplatID.BLOCK_OTHER, 0, false));

		assertEquals(HitCategory.DIRECT_MISS, HitsplatClassifier.classifyIncoming(HitsplatID.BLOCK_ME, 0));
		assertEquals(HitCategory.DIRECT_HIT, HitsplatClassifier.classifyIncoming(HitsplatID.DAMAGE_ME, 18));
		assertEquals(HitCategory.HEAL, HitsplatClassifier.classifyIncoming(HitsplatID.HEAL, 20));
		assertEquals(HitCategory.PRAYER_DRAIN, HitsplatClassifier.classifyIncoming(HitsplatID.PRAYER_DRAIN, 4));
		assertEquals(HitCategory.STATUS_POISON, HitsplatClassifier.classifyIncoming(HitsplatID.POISON, 6));
	}

	@Test
	public void tracksDualTimersWeaponComparisonStatusDamageAndHistory()
	{
		CombatSessionTracker tracker = new CombatSessionTracker();
		tracker.setIdleTimeoutTicks(5);
		tracker.updateEquippedWeapon(ItemID.ABYSSAL_WHIP, "Abyssal whip");

		// Unrelated NPC #999 taking poison must be ignored
		tracker.onOutgoingHitsplat(999, "Random Goblin", 2, HitCategory.STATUS_POISON, 6, 100);
		assertFalse(tracker.snapshot().isSessionStarted());

		// Engage Vorkath (NPC #42) at tick 100 with Whip
		tracker.onOutgoingHitsplat(42, "Vorkath", 732, HitCategory.DIRECT_HIT, 24, 100);
		tracker.onGameTick(101);
		tracker.onOutgoingHitsplat(42, "Vorkath", 732, HitCategory.DIRECT_MISS, 0, 102);
		tracker.onGameTick(102);
		tracker.onOutgoingHitsplat(42, "Vorkath", 732, HitCategory.STATUS_VENOM, 10, 103);
		tracker.onIncomingHitsplat(HitCategory.DIRECT_HIT, 16, 103);
		tracker.onIncomingHitsplat(HitCategory.DIRECT_MISS, 0, 103);
		tracker.onIncomingHitsplat(HitCategory.HEAL, 20, 103);
		tracker.onGameTick(103);

		// Swap to Osmumten's fang, fire a special attack, and land a max hit splat
		tracker.updateEquippedWeapon(ItemID.OSMUMTENS_FANG, "Osmumten's fang");
		tracker.recordSpecialAttackUsed(104);
		tracker.onOutgoingHitsplat(42, "Vorkath", 732, HitCategory.DIRECT_MAX_HIT, 48, 104);
		tracker.recordSkillXp(Skill.STRENGTH, 288, 104);
		tracker.recordSkillXp(Skill.HITPOINTS, 96, 104);
		tracker.onGameTick(104);
		tracker.addSupplyCostGp(12_500L);

		FightRecord kill1 = tracker.onNpcDeath(42, 104, 1_700_000_000_000L);
		tracker.recordNpcLootValue("Vorkath", 140_000L);
		assertNotNull(kill1);
		assertEquals("Vorkath", kill1.getNpcName());
		assertEquals(5, kill1.getDurationTicks());
		assertEquals(72L, kill1.getDirectDamage());
		assertEquals(10L, kill1.getStatusDamage());
		assertEquals(48, kill1.getMaxHit());
		assertEquals(48, kill1.getKillingHitDamage());
		assertEquals(16L, kill1.getDamageTaken());
		assertEquals(20L, kill1.getHealingReceived());
		assertEquals(12_500L, kill1.getSupplyCostGp());
		assertEquals(140_000L, kill1.getLootValueGp());
		assertEquals(127_500L, kill1.getNetProfitGp());
		assertEquals("Osmumten's fang", kill1.getPrimaryWeaponName());

		// Advance 20 idle ticks after kill: Active ticks must NOT bleed any idle-tail ticks!
		for (int t = 105; t <= 124; t++)
		{
			tracker.onGameTick(t);
		}

		SessionSnapshot snap = tracker.snapshot();
		assertTrue(snap.isSessionStarted());
		assertFalse("Should be out of active combat immediately after all engaged NPCs die", snap.isInActiveCombat());
		assertEquals("Active ticks must stay exact (5 ticks = 3.0s) with zero post-kill idle tail", 5, snap.getActiveTicks());
		assertTrue("Active DPS must exceed continuous Session DPS after idle gap",
			snap.getActiveDps() > snap.getSessionDps());
		assertEquals(82L, snap.getTotalDamage());
		assertEquals(2, snap.getTotalHitsLanded());
		assertEquals(1, snap.getTotalMisses());
		assertEquals(48, snap.getMaxHit());
		assertEquals(1, snap.getNativeMaxSplats());
		assertEquals(1, snap.getSessionKills());
		assertEquals(1, snap.getBestHitStreak());
		assertEquals(1, snap.getWorstMissStreak());
		assertEquals(48.0, snap.getAverageKillingHit(), 0.01);
		assertEquals(384L, snap.getTotalCombatXpGained());
		assertEquals(2, snap.getSkillXp().size());
		assertEquals(1, snap.getSpec().getUses());
		assertEquals(1, snap.getSpec().getHits());
		assertEquals(48, snap.getSpec().getMaxHit());
		assertEquals(10L, snap.getStatusAndDefense().getVenomDealt());
		assertEquals(50.0, snap.getStatusAndDefense().getEvadePercent(), 0.01);

		// Verify per-weapon breakdown sorted by damage (Fang 48 > Whip 24)
		List<WeaponStats.Snapshot> weapons = snap.getWeapons();
		assertEquals(2, weapons.size());
		assertEquals("Osmumten's fang", weapons.get(0).getWeaponName());
		assertEquals(48L, weapons.get(0).getTotalDamage());
		assertEquals(100.0, weapons.get(0).getAccuracyPercent(), 0.01);
		assertEquals("Abyssal whip", weapons.get(1).getWeaponName());
		assertEquals(24L, weapons.get(1).getTotalDamage());
		assertEquals(50.0, weapons.get(1).getAccuracyPercent(), 0.01);

		// Verify hit distribution buckets sum to 100%
		double pctSum = 0.0;
		for (HitDistribution.Bucket b : snap.getHitBuckets())
		{
			pctSum += b.getPercent();
		}
		assertEquals(100.0, pctSum, 0.1);

		// Verify CSV and summary exports
		String summaryText = tracker.formatSummaryText(12_500L, 140_000L, true);
		assertTrue(summaryText.contains("Vorkath"));
		assertTrue(summaryText.contains("Osmumten's fang"));
		assertTrue(summaryText.contains("Specs: 1 uses"));
		String csv = tracker.formatHistoryCsv();
		assertTrue(csv.contains("Vorkath,732,1,"));
		assertTrue(csv.contains(",140000,12500,127500"));

		// Verify HistorySerializer round-trip and malformed input resilience
		HistorySerializer serializer = new HistorySerializer(RuneLiteAPI.GSON);
		String json = serializer.serialize(snap.getTargetSummaries());
		List<TargetSummary> restored = serializer.deserialize(json);
		assertEquals(1, restored.size());
		assertEquals("Vorkath", restored.get(0).getNpcName());
		assertEquals(1, restored.get(0).getKills());
		assertEquals(12_500L, restored.get(0).getSupplyCostPerKillGp());
		assertEquals(140_000L, restored.get(0).getLootPerKillGp());
		assertEquals(127_500L, restored.get(0).getNetProfitPerKillGp());
		assertTrue(serializer.deserialize("bad json").isEmpty());
		assertTrue(serializer.deserialize("").isEmpty());

		// Verify Pin A/B preserves baseline across resetSessionOnly
		tracker.pinCurrentComparison(50_000L, 450_000L);
		tracker.resetSessionOnly();
		PinnedComparison pin = tracker.snapshot().getPinnedComparison();
		assertNotNull("Pinned Setup A must survive resetSessionOnly for Setup B testing", pin);
		assertTrue(pin.getLabel().contains("Vorkath"));
		assertEquals(450_000L, pin.getNetProfitPerHour());
		tracker.clearPinnedComparison();
		assertEquals(null, tracker.snapshot().getPinnedComparison());
	}

	@Test
	public void discardsIdleTailWhenDisengagingWithoutKill()
	{
		CombatSessionTracker tracker = new CombatSessionTracker();
		tracker.setIdleTimeoutTicks(5);
		tracker.updateEquippedWeapon(ItemID.ABYSSAL_WHIP, "Abyssal whip");

		tracker.onOutgoingHitsplat(7, "Bandos", 624, HitCategory.DIRECT_HIT, 30, 10);
		for (int t = 11; t <= 25; t++)
		{
			tracker.onGameTick(t);
		}
		SessionSnapshot snap = tracker.snapshot();
		assertFalse(snap.isInActiveCombat());
		assertEquals("Idle ticks after disengaging without a kill must not inflate activeTicks", 1, snap.getActiveTicks());
		assertTrue("Session ticks must continue counting continuously", snap.getSessionTicks() >= 15);
	}

	@Test
	public void capturesPreHitsplatFirstAttackXpAndIgnoresAbandonedDeathsAndAlchs()
	{
		CombatSessionTracker tracker = new CombatSessionTracker();
		tracker.setIdleTimeoutTicks(5);
		tracker.updateEquippedWeapon(ItemID.ABYSSAL_WHIP, "Abyssal whip");

		// XP drop arrives 1 tick BEFORE first hitsplat (standard OSRS behavior)
		tracker.recordSkillXp(Skill.ATTACK, 80, 50);
		tracker.recordSkillXp(Skill.HITPOINTS, 26, 50);
		assertFalse("XP alone should not start a combat session before a hitsplat", tracker.snapshot().isSessionStarted());

		// First hitsplat lands at tick 51 -> buffered pre-session XP must flush in
		tracker.onOutgoingHitsplat(12, "Abyssal demon", 124, HitCategory.DIRECT_HIT, 20, 51);
		assertEquals(106L, tracker.snapshot().getTotalCombatXpGained());

		// Advance 30 idle ticks so combat ends, then cast High Alch (Magic XP) and have NPC #12 die to someone else
		for (int t = 52; t <= 82; t++)
		{
			tracker.onGameTick(t);
		}
		tracker.recordSkillXp(Skill.MAGIC, 65, 82);
		assertEquals("Out-of-combat High Alch Magic XP must not inflate Combat XP",
			106L, tracker.snapshot().getTotalCombatXpGained());
		assertEquals("Abandoned NPC dying 30+ ticks later must not record a fake kill",
			null, tracker.onNpcDeath(12, 82, 1_700_000_000_000L));
	}

	@Test
	public void pluginIconsAreValidCompactPngs() throws IOException
	{
		BufferedImage sidebarIcon = ImageUtil.loadImageResource(CombatBreakdownPlugin.class, "/com/combatbreakdown/icon.png");
		assertNotNull("Sidebar icon missing", sidebarIcon);
		assertEquals(16, sidebarIcon.getWidth());
		assertEquals(16, sidebarIcon.getHeight());

		File rootIconFile = new File("icon.png");
		assertTrue("Repository root icon.png missing", rootIconFile.isFile());
		BufferedImage hubIcon = ImageIO.read(rootIconFile);
		assertNotNull("Repository root icon.png invalid", hubIcon);
		assertTrue("Plugin Hub icon width must be <= 48", hubIcon.getWidth() > 0 && hubIcon.getWidth() <= 48);
		assertTrue("Plugin Hub icon height must be <= 72", hubIcon.getHeight() > 0 && hubIcon.getHeight() <= 72);
	}

	@Test
	public void tickOneNotDoubleCountedAndFirstSwapWeaponGetsPendingTicks()
	{
		CombatSessionTracker tracker = new CombatSessionTracker();
		tracker.setIdleTimeoutTicks(10);
		tracker.updateEquippedWeapon(ItemID.ABYSSAL_WHIP, "Abyssal whip");

		// Hitsplat on tick 100 followed by GameTick(100) must keep sessionTicks == 1
		tracker.onOutgoingHitsplat(1, "Vorkath", 732, HitCategory.DIRECT_HIT, 30, 100);
		tracker.onGameTick(100);
		assertEquals(1, tracker.snapshot().getSessionTicks());

		// Swap to a new weapon not yet seen; pending ticks 101-103 must be credited to it on first hit at 104
		tracker.updateEquippedWeapon(ItemID.OSMUMTENS_FANG, "Osmumten's fang");
		tracker.onGameTick(101);
		tracker.onGameTick(102);
		tracker.onGameTick(103);
		tracker.onOutgoingHitsplat(1, "Vorkath", 732, HitCategory.DIRECT_HIT, 40, 104);
		tracker.onGameTick(104);

		List<WeaponStats.Snapshot> weapons = tracker.snapshot().getWeapons();
		WeaponStats.Snapshot fang = weapons.stream()
			.filter(w -> "Osmumten's fang".equals(w.getWeaponName()))
			.findFirst()
			.orElse(null);
		assertNotNull(fang);
		assertEquals(4, fang.getActiveTicks());
	}

	@Test
	public void capturesSecondKillPreHitXpAndExpiresStaleAlchXp()
	{
		CombatSessionTracker tracker = new CombatSessionTracker();
		tracker.setIdleTimeoutTicks(5);
		tracker.updateEquippedWeapon(ItemID.ABYSSAL_WHIP, "Abyssal whip");

		// Continuous alching before combat: only last 5 ticks survive; tick 10 expires
		tracker.recordSkillXp(Skill.MAGIC, 65, 10);
		tracker.recordSkillXp(Skill.MAGIC, 65, 13);
		tracker.recordSkillXp(Skill.MAGIC, 65, 16); // tick 10 expired (16 - 10 = 6 > 5)
		tracker.onOutgoingHitsplat(1, "Vorkath", 732, HitCategory.DIRECT_HIT, 30, 17);
		tracker.onGameTick(17);
		assertEquals(130L, tracker.snapshot().getTotalCombatXpGained());
		tracker.onNpcDeath(1, 17, 1_000L);

		// Long 20-tick respawn gap (> 6 ticks) before Kill 2
		for (int t = 18; t <= 37; t++)
		{
			tracker.onGameTick(t);
		}
		// Kill 2 opening hit XP arrives 1 tick before hitsplat
		tracker.recordSkillXp(Skill.STRENGTH, 120, 38);
		tracker.onOutgoingHitsplat(2, "Vorkath", 732, HitCategory.DIRECT_HIT, 30, 39);
		assertEquals(250L, tracker.snapshot().getTotalCombatXpGained());
	}

	@Test
	public void rollingDpsDecaysOverIdleTicksAndPausePreservesState()
	{
		CombatSessionTracker tracker = new CombatSessionTracker();
		tracker.setIdleTimeoutTicks(5);
		tracker.updateEquippedWeapon(ItemID.ABYSSAL_WHIP, "Abyssal whip");

		tracker.onOutgoingHitsplat(1, "Goblin", 2, HitCategory.DIRECT_HIT, 30, 100);
		tracker.onGameTick(100);
		double initialRolling = tracker.snapshot().getRolling30sDps();
		assertEquals(50.0, initialRolling, 0.01);

		// Stand idle for 9 ticks (sessionTicks = 10 -> 6.0s): rolling DPS decays to 30 / 6.0 = 5.0
		for (int t = 101; t <= 109; t++)
		{
			tracker.onGameTick(t);
		}
		assertEquals(5.0, tracker.snapshot().getRolling30sDps(), 0.01);

		// Pause for 100 ticks: rolling DPS must not be pruned and death while paused must be ignored
		tracker.setPaused(true);
		for (int t = 110; t <= 209; t++)
		{
			tracker.onGameTick(t);
		}
		assertEquals(null, tracker.onNpcDeath(1, 209, 2_000L));
		assertEquals(5.0, tracker.snapshot().getRolling30sDps(), 0.01);

		// Resume: fight must still complete cleanly
		tracker.setPaused(false);
		assertNotNull(tracker.onNpcDeath(1, 210, 3_000L));
	}

	@Test
	public void sortsTargetSummariesNewestFirstAndHandlesIncomingRecycledAndZeroKillEdgeCases()
	{
		CombatSessionTracker tracker = new CombatSessionTracker();
		tracker.setIdleTimeoutTicks(5);
		tracker.updateEquippedWeapon(ItemID.ABYSSAL_WHIP, "Abyssal whip");

		// Incoming damage before any outgoing attack must not start a session
		tracker.onIncomingHitsplat(HitCategory.DIRECT_HIT, 10, 50);
		assertFalse(tracker.snapshot().isSessionStarted());

		// Splashed 0-damage hit then NPC dies must not count as a kill
		tracker.onOutgoingHitsplat(5, "Imp", 2, HitCategory.DIRECT_MISS, 0, 60);
		assertEquals(null, tracker.onNpcDeath(5, 60, 1_000L));
		assertEquals(0, tracker.snapshot().getSessionKills());

		// Recycled npcIndex with different NPC name must create a new fight
		tracker.onOutgoingHitsplat(7, "Goblin", 2, HitCategory.DIRECT_HIT, 5, 70);
		tracker.onOutgoingHitsplat(7, "Hobgoblin", 28, HitCategory.DIRECT_HIT, 15, 71);
		FightRecord hob = tracker.onNpcDeath(7, 71, 2_000L);
		assertNotNull(hob);
		assertEquals("Hobgoblin", hob.getNpcName());
		assertEquals(15L, hob.getDirectDamage());

		// Kill 2 different targets at different timestamps; newest must sort first
		tracker.onOutgoingHitsplat(8, "Cow", 2, HitCategory.DIRECT_HIT, 8, 80);
		tracker.onNpcDeath(8, 80, 5_000L);

		List<TargetSummary> sorted = tracker.getTargetSummariesSorted();
		assertEquals(2, sorted.size());
		assertEquals("Cow", sorted.get(0).getNpcName());
		assertEquals("Hobgoblin", sorted.get(1).getNpcName());
	}
}
