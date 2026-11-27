-- V2: Create apps table
CREATE TABLE apps (
                      id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                      user_id UUID NOT NULL,
                      app_name VARCHAR(100) NOT NULL,
                      subdomain VARCHAR(255) UNIQUE NOT NULL,
                      container_name VARCHAR(100) NOT NULL,
                      git_url TEXT NOT NULL,
                      git_branch VARCHAR(100) NOT NULL DEFAULT 'main',
                      java_version VARCHAR(10),
                      status VARCHAR(20) NOT NULL DEFAULT 'deploying',
                      deployed_at TIMESTAMP NOT NULL DEFAULT NOW(),
                      updated_at TIMESTAMP NOT NULL DEFAULT NOW(),

    -- Foreign key
                      CONSTRAINT fk_apps_user FOREIGN KEY (user_id)
                          REFERENCES users(id) ON DELETE CASCADE
);

-- Indexes for performance
CREATE INDEX idx_apps_user_id ON apps(user_id);
CREATE INDEX idx_apps_subdomain ON apps(subdomain);
CREATE INDEX idx_apps_status ON apps(status);

-- Comments for documentation
COMMENT ON TABLE apps IS 'Deployed applications';
COMMENT ON COLUMN apps.status IS 'Possible values: deploying, running, stopped, failed';