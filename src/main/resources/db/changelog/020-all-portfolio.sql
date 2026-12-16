-- Every user has a top-level portfolio called "All" (the only one with no parent) that contains all the others.
-- Existing users get one, and their current top-level portfolios move beneath it.
INSERT INTO portfolio (user_id, name, is_active)
SELECT id, 'All', TRUE FROM app_user;

UPDATE portfolio
SET parent_id = (SELECT root.id FROM portfolio root
                 WHERE root.user_id = portfolio.user_id AND root.parent_id IS NULL AND root.name = 'All'
                 ORDER BY root.id DESC LIMIT 1)
WHERE parent_id IS NULL
  AND id NOT IN (SELECT MAX(id) FROM portfolio WHERE parent_id IS NULL AND name = 'All' GROUP BY user_id);
