import React, { useEffect } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useMemberSession } from '../../contexts/memberSession';
import PageLoading from '../common/PageLoading';

const ProtectedRoute = ({ children, preload }) => {
  const location = useLocation();
  const { token, status, loadMember, initialized } = useMemberSession();

  useEffect(() => {
    if (token && preload) {
      // Download code while authentication runs; protected content still waits below.
      preload().catch(() => {});
    }
  }, [token, preload]);

  useEffect(() => {
    if (token && status === 'idle') {
      loadMember();
    }
  }, [loadMember, status, token]);

  if (!initialized) return <PageLoading message="로그인 상태를 확인하고 있습니다." />;

  if (!token) {
    const next = encodeURIComponent(location.pathname + location.search);
    return <Navigate to={`/login?next=${next}`} replace />;
  }

  if (status === 'idle' || status === 'loading') {
    return <PageLoading message="회원 정보를 불러오는 중입니다." />;
  }

  if (status === 'error') {
    return <main className="member-session-state" role="alert">회원 정보를 불러오지 못했습니다. <button type="button" onClick={loadMember}>다시 시도</button></main>;
  }

  return children;
};

export default ProtectedRoute;
