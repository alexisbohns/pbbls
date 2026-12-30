-- Milestones, once more (#1944).
--
-- A check_achievements or claim_blue_pebble call that had read the old amounts just
-- before 20270102090100 committed records its unlock right after, unpaid. This
-- waits for such calls and pays them. It writes nothing for anyone already paid.
select private.pay_past_milestones();
