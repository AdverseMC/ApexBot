package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Member;
import dev.apexbot.network.TeamPackets.Members;
import java.util.List;

/** Who is in a team. */
final class MembersScreen extends TickListScreen<Member> {
	private static final Texts TEXTS = new Texts("Add shown", "Everyone the search finds joins this team", "Remove shown", "Everyone the search finds leaves this team", "");

	private final String team;

	MembersScreen(final TeamScreen lastScreen, final String team) {
		super(lastScreen, "Members of team " + team, TEXTS);
		this.team = team;
	}

	@Override
	void refresh() {
		MainMenu.ask(new Ask(Action.MEMBERS, this.team, ""));
	}

	void show(final Members members) {
		if (members.team().equals(this.team)) {
			this.show(members.everyone());
		}
	}

	@Override
	boolean isTicked(final Member member) {
		return member.team().equals(this.team);
	}

	@Override
	String text(final Member member) {
		return member.name() + (!member.isHere() ? " (offline)" : member.team().isEmpty() || this.isTicked(member) ? "" : " (" + member.team() + ")");
	}

	@Override
	void change(final List<Member> members, final boolean isJoining) {
		List<String> names = members.stream().map(Member::name).toList();
		MainMenu.askInParts(names, lines -> new Ask(isJoining ? Action.ADD : Action.REMOVE, this.team, lines));
		// By name, because the tick may be older than what the server said last
		this.expect(
			this.everyone().stream().map(member -> names.contains(member.name()) ? new Member(member.name(), isJoining ? this.team : "", member.isHere()) : member).toList(),
			isJoining && members.stream().anyMatch(member -> !member.team().isEmpty())
		);
	}
}