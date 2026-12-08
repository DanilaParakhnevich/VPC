ALTER TABLE tracks ADD COLUMN subtitle_path_id text;
ALTER TABLE tracks ADD CONSTRAINT tracks_subtitlepath_uniq UNIQUE (subtitle_path_id);
