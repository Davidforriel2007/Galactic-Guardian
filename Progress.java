/**
 * Progress holds the persistent upgrade and progression data for
 * Space Boss Shooter (GAME_SPEC 10; ARCHITECTURE 8). It is pure model state:
 * no Swing, no file IO, no system clocks. The single live instance is owned by
 * the frame layer; persistence is the separate responsibility of SaveManager.
 *
 * <p>Purchasing rules (GAME_SPEC 10): a purchase checks the configured cap
 * first and then the available funds. A successful purchase deducts the exact
 * configured cost and increases the corresponding level by one. A rejected
 * purchase changes nothing. Rewards are nonnegative and saturate at
 * {@link Integer#MAX_VALUE} to avoid overflow.</p>
 */
public final class Progress {

    private int points;
    private int bulletDamage;
    private int startingShields;

    /**
     * Creates default progression: 0 points, the configured base bullet damage
     * and a single starting shield (GAME_SPEC 10 initial defaults).
     */
    public Progress() {
        this(0, GameConfig.BASE_DAMAGE, 1);
    }

    /**
     * Creates progression with explicit values, validating each range so an
     * invalid state can never be constructed (GAME_SPEC 10: nonnegative
     * points, damage within configured bounds, shields 1 to the shield cap).
     *
     * @param points          available currency, must be nonnegative
     * @param bulletDamage    permanent bullet damage, within
     *                        {@link GameConfig#BASE_DAMAGE} to
     *                        {@link GameConfig#MAX_DAMAGE} inclusive
     * @param startingShields starting shield count, 1 to
     *                        {@link GameConfig#MAX_SHIELDS} inclusive
     * @throws IllegalArgumentException if any value is out of range
     */
    public Progress(int points, int bulletDamage, int startingShields) {
        if (points < 0) {
            throw new IllegalArgumentException("points must be nonnegative: " + points);
        }
        if (bulletDamage < GameConfig.BASE_DAMAGE || bulletDamage > GameConfig.MAX_DAMAGE) {
            throw new IllegalArgumentException(
                    "bulletDamage out of range " + GameConfig.BASE_DAMAGE + ".."
                            + GameConfig.MAX_DAMAGE + ": " + bulletDamage);
        }
        if (startingShields < 1 || startingShields > GameConfig.MAX_SHIELDS) {
            throw new IllegalArgumentException(
                    "startingShields out of range 1.." + GameConfig.MAX_SHIELDS + ": "
                            + startingShields);
        }
        this.points = points;
        this.bulletDamage = bulletDamage;
        this.startingShields = startingShields;
    }

    /** @return the current available currency */
    public int getPoints() {
        return points;
    }

    /** @return the permanent bullet damage applied to fresh runs */
    public int getBulletDamage() {
        return bulletDamage;
    }

    /** @return the permanent starting shield count applied to fresh runs */
    public int getStartingShields() {
        return startingShields;
    }

    /**
     * Attempts to buy one permanent bullet-damage level. Checks the damage cap
     * first, then the funds. On success deducts {@link GameConfig#DAMAGE_COST}
     * points and increases damage by one; on rejection changes nothing.
     *
     * @return {@link UpgradeResult#SUCCESS}, {@link UpgradeResult#AT_CAP} if
     *         already at {@link GameConfig#MAX_DAMAGE}, or
     *         {@link UpgradeResult#INSUFFICIENT_POINTS}
     */
    public UpgradeResult buyDamage() {
        if (bulletDamage >= GameConfig.MAX_DAMAGE) {
            return UpgradeResult.AT_CAP;
        }
        if (points < GameConfig.DAMAGE_COST) {
            return UpgradeResult.INSUFFICIENT_POINTS;
        }
        points -= GameConfig.DAMAGE_COST;
        bulletDamage++;
        return UpgradeResult.SUCCESS;
    }

    /**
     * Attempts to buy one permanent starting-shield level. Checks the shield
     * cap first, then the funds. On success deducts
     * {@link GameConfig#SHIELD_COST} points and increases starting shields by
     * one; on rejection changes nothing.
     *
     * @return {@link UpgradeResult#SUCCESS}, {@link UpgradeResult#AT_CAP} if
     *         already at {@link GameConfig#MAX_SHIELDS}, or
     *         {@link UpgradeResult#INSUFFICIENT_POINTS}
     */
    public UpgradeResult buyShield() {
        if (startingShields >= GameConfig.MAX_SHIELDS) {
            return UpgradeResult.AT_CAP;
        }
        if (points < GameConfig.SHIELD_COST) {
            return UpgradeResult.INSUFFICIENT_POINTS;
        }
        points -= GameConfig.SHIELD_COST;
        startingShields++;
        return UpgradeResult.SUCCESS;
    }

    /**
     * Adds reward points to the available balance. Negative awards are
     * rejected; addition saturates at {@link Integer#MAX_VALUE} so the balance
     * can never overflow to a negative value.
     *
     * @param points number of points to add, must be nonnegative
     * @throws IllegalArgumentException if {@code points} is negative
     */
    public void award(int points) {
        if (points < 0) {
            throw new IllegalArgumentException("cannot award negative points: " + points);
        }
        long sum = (long) this.points + points;
        this.points = sum > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) sum;
    }
}
