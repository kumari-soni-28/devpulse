import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import { authApi, userApi } from '../api/services';

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [token, setToken] = useState(() => localStorage.getItem('devpulse_token'));
  const skipNextRefreshRef = useRef(false);
  const [user, setUser] = useState(() => {
    try {
      const saved = localStorage.getItem('devpulse_user');
      return saved ? JSON.parse(saved) : null;
    } catch {
      return null;
    }
  });
  const [initializing, setInitializing] = useState(Boolean(localStorage.getItem('devpulse_token')));

  const clearSession = useCallback(() => {
    localStorage.removeItem('devpulse_token');
    localStorage.removeItem('devpulse_user');
    setToken(null);
    setUser(null);
  }, []);

  const refreshProfile = useCallback(async () => {
    if (!localStorage.getItem('devpulse_token')) {
      setInitializing(false);
      return null;
    }
    try {
      const profile = await userApi.getMe();
      setUser(profile);
      localStorage.setItem('devpulse_user', JSON.stringify(profile));
      return profile;
    } catch {
      clearSession();
      return null;
    } finally {
      setInitializing(false);
    }
  }, [clearSession]);

  useEffect(() => {
    if (token) {
      if (skipNextRefreshRef.current) {
        skipNextRefreshRef.current = false;
        setInitializing(false);
        return;
      }
      refreshProfile();
    } else {
      setInitializing(false);
    }
  }, [token, refreshProfile]);

  useEffect(() => {
    const onUnauthorized = () => clearSession();
    window.addEventListener('devpulse:unauthorized', onUnauthorized);
    return () => window.removeEventListener('devpulse:unauthorized', onUnauthorized);
  }, [clearSession]);

  const persistSession = (authResponse) => {
    skipNextRefreshRef.current = true;
    localStorage.setItem('devpulse_token', authResponse.accessToken);
    localStorage.setItem('devpulse_user', JSON.stringify(authResponse.user));
    setToken(authResponse.accessToken);
    setUser(authResponse.user);
  };

  const login = async (identifier, password) => {
    const data = await authApi.login({ identifier, password });
    persistSession(data);
    return data;
  };

  const register = async (payload) => {
    const data = await authApi.register(payload);
    persistSession(data);
    return data;
  };

  const logout = () => {
    if (localStorage.getItem('devpulse_token') && typeof authApi.logout === 'function') {
      Promise.resolve(authApi.logout()).catch(() => {});
    }
    clearSession();
  };

  const hasRole = (...roles) => {
    if (!user?.roles) return false;
    return roles.some((role) => user.roles.includes(role));
  };

  return (
    <AuthContext.Provider
      value={{
        user,
        token,
        initializing,
        isAuthenticated: Boolean(token && user),
        login,
        register,
        logout,
        refreshProfile,
        hasRole,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return ctx;
}
