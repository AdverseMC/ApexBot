package dev.apexbot.command;

import com.mojang.authlib.properties.Property;

/**
 * What the Apprentice looks like: Herobrine. The picture is on Mojang's skin server, and this is the signed link to it, which is
 * the only kind of skin that players without the mod can see. For another one, upload it to mineskin.org and replace both texts.
 */
public final class ApprenticeSkin {
	private static final String VALUE = "ewogICJ0aW1lc3RhbXAiIDogMTc4NzQyMDk5NjYzNCwKICAicHJvZmlsZUlkIiA6ICIxMGUzZmY0NDQ4NDA0MjM4OWY3ZmNjZGY5MzYwYzA0ZSIsCiAgInBy"
		+ "b2ZpbGVOYW1lIiA6ICJBSV9BZ2VudCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAg"
		+ "ICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9jZDIxNTFlYjIzZGY3OTFmNmYyYjMwOTc2MTQ3MWI5MmU4ZmZiNzBm"
		+ "MzY0MWU5ZDFkZjU1ZjMzNTIzNDJmMGYiCiAgICB9CiAgfQp9";
	private static final String SIGNATURE = "MU4rXTOgv+lgM1Y8RFHPHoc9ah035ANbUmJAmra+xT4J/SHsQjuE4QjwiumBwraeWf5un3o1v62zPY2BBDe9Zxj2qbjUR398GIT8hHfOuVLhg6OyOk5kpbvV"
		+ "zLkIUMgIH+1SFxlRUX72+CfLQxzB7Dxn+gcA7WeDonobayBH+a5VCaMaNmkxq923C1aTX7wHQri/61k9LwfqPVYASu4daHWQUBli2nz741iNHh6Yo23rz2u/"
		+ "fSWbp8UroxT/lY3Gkf6hfPW2Ky3UY6HRXBfnJND8REChn7CSP/PWYGIhD3Rcn4bkgLvj0swpM51kGZpC/jWZ408F8IqByHSdXchTtDDt3PzoKnvrlVX3kML1"
		+ "WHlokGatYYz8I1ZY6UeDBvaEBVUZYwuldzRuW0Ew2L3Y02dNSifntjppaJbKx4ZJq6rOs9Xs5iYQw1CJgNqGbpjqA4+gvDf03vBlHFSUEehDmpSvmt+hJ7Ns"
		+ "+3pZHR6HgRnIPm6zWopL5rtW5jdFJBjkRlbb3p5mDViOoxWsv8GHzl1+NMoXY/kK2wPJYzOaUf40OuFecQPp3nWnQKIaWR7v2dKuE9X6b76f7c8B8jlLSlJs"
		+ "62X0/rLKNqC1s8WdEjzo9FWMICJhmVvKussY7uGa1MJivfpOY26KPoHJQy2BAROyVW9CWoqTxnVGC2vnwXM=";

	public static final Property SKIN = new Property("textures", VALUE, SIGNATURE);

	private ApprenticeSkin() {
	}
}
