/*
 * Copyright (c) 2002-2026, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.apimanager.service.openapi;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * One operation of an OpenAPI document: a method on a path template, with what the import needs to build a route.
 */
public final class OpenApiOperation
{
    private final String _strMethod;
    private final String _strPath;
    private final String _strOperationId;
    private final List<String> _listTags;
    private final boolean _bSse;
    private final Map<String, Map<String, Object>> _mapPathParameters;

    /**
     * @param strMethod
     *            the HTTP method, upper case
     * @param strPath
     *            the path template, relative to the base path of the import (starts with /)
     * @param strOperationId
     *            the operation id, may be null
     * @param listTags
     *            the tags
     * @param bSse
     *            true if a response is a server-sent event stream (text/event-stream)
     * @param mapPathParameters
     *            the schema of each declared path parameter, by name
     */
    public OpenApiOperation( final String strMethod, final String strPath, final String strOperationId, final List<String> listTags, final boolean bSse,
            final Map<String, Map<String, Object>> mapPathParameters )
    {
        _strMethod = strMethod;
        _strPath = strPath;
        _strOperationId = strOperationId;
        _listTags = Collections.unmodifiableList( listTags );
        _bSse = bSse;
        _mapPathParameters = Collections.unmodifiableMap( mapPathParameters );
    }

    public String getMethod( )
    {
        return _strMethod;
    }

    public String getPath( )
    {
        return _strPath;
    }

    public String getOperationId( )
    {
        return _strOperationId;
    }

    public List<String> getTags( )
    {
        return _listTags;
    }

    public boolean isSse( )
    {
        return _bSse;
    }

    public Map<String, Map<String, Object>> getPathParameters( )
    {
        return _mapPathParameters;
    }

    /**
     * @return "GET /path", the key of the operation
     */
    public String getKey( )
    {
        return _strMethod + " " + _strPath;
    }

    @Override
    public String toString( )
    {
        return getKey( );
    }
}
