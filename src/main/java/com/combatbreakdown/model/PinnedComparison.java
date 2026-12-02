package com.combatbreakdown.model;

import lombok.Value;

@Value
public class PinnedComparison
{
	String label;
	String primaryWeapon;
	double activeDps;
	double accuracyPercent;
	double combatXpPerHour;
	long netProfitPerHour;
}
